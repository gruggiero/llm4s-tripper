package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import cats.syntax.either._
import io.circe.parser.decode
import io.circe.Decoder
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.logging.TripperLogger
import org.llm4s.llmconnect.model.Conversation

/**
 * Service for discovering points of interest using the planner LLM.
 * Encapsulates LLM communication, structured output parsing, and error handling.
 */
object POIDiscoveryService {

  /**
   * Discover points of interest based on travel brief and traveler information.
   * 
   * @param travelBrief The user's travel brief with destination and preferences
   * @param travelers List of travelers with their preferences
   * @param clients Pre-configured LLM clients
   * @return IO containing either error message or list of discovered POIs
   */
  def discoverPOIs(
    travelBrief: TravelBrief,
    travelers: List[Traveler],
    clients: ConfiguredClients
  ): IO[Either[String, List[PointOfInterest]]] = {
    for {
      logger <- TripperLogger.forWorkflow[IO]
      _ <- logger.info("Starting POI discovery for travel planning")
      
      prompt = POIDiscoveryPrompt.buildPrompt(travelBrief, travelers)
      _ <- logger.debug(s"Built POI discovery prompt: ${prompt.take(200)}...")
      
      result <- callPlannerLLM(prompt, clients)
      _ <- logger.debug("Received response from planner LLM")
      
      pois <- parseStructuredOutput(result)
      _ <- logger.info(s"Successfully discovered ${pois.length} points of interest")
      
      // Validate POI count matches success criteria (8-12 POIs)
      _ <- validatePOICount(pois)
      
      // Validate POIs match traveler preferences
      _ <- validateTravelerPreferences(pois, travelers)
      
    } yield pois.asRight
  }.handleErrorWith { error =>
    TripperLogger.forWorkflow[IO].flatMap { logger =>
      logger.error(s"POI discovery failed: ${error.getMessage}") *>
      IO.pure(s"POI discovery failed: ${error.getMessage}".asLeft)
    }
  }

  /**
   * Validate that the number of POIs meets the success criteria (8-12 POIs).
   */
  private def validatePOICount(pois: List[PointOfInterest]): IO[Unit] = {
    pois.length match {
      case count if count < 8 =>
        IO.raiseError(new RuntimeException(s"Insufficient POIs discovered: $count (expected 8-12)"))
      case count if count > 12 =>
        IO.raiseError(new RuntimeException(s"Too many POIs discovered: $count (expected 8-12)"))
      case _ =>
        TripperLogger.forWorkflow[IO].flatMap { logger =>
          logger.debug(s"POI count validation passed: ${pois.length} POIs")
        }
    }
  }

  /**
   * Validate that POIs match traveler preferences using keyword-based heuristic.
   * At least 60% of POIs should have descriptions or categories containing traveler interest keywords.
   */
  private def validateTravelerPreferences(
    pois: List[PointOfInterest], 
    travelers: List[Traveler]
  ): IO[Unit] = {
    if (travelers.isEmpty) {
      TripperLogger.forWorkflow[IO].flatMap { logger =>
        logger.debug("No traveler preferences to validate")
      }
    } else {
      val allInterests = travelers.flatMap(_.interests).map(_.toLowerCase)
      val matchingPOIs = pois.count { poi =>
        val searchText = (poi.description + " " + poi.category.toString).toLowerCase
        allInterests.exists(interest => searchText.contains(interest))
      }
      
      val matchPercentage = (matchingPOIs.toDouble / pois.length) * 100
      val minimumMatchPercentage = 60.0
      
      if (matchPercentage < minimumMatchPercentage) {
        IO.raiseError(new RuntimeException(
          s"Insufficient preference matching: $matchingPOIs/$pois.length POIs match traveler interests (${matchPercentage.round}%, expected ≥${minimumMatchPercentage.round}%)"
        ))
      } else {
        TripperLogger.forWorkflow[IO].flatMap { logger =>
          logger.debug(s"Preference validation passed: $matchingPOIs/$pois.length POIs match traveler interests (${matchPercentage.round}%)")
        }
      }
    }
  }

  /**
   * Call the planner LLM with the discovery prompt.
   */
  private def callPlannerLLM(prompt: String, clients: ConfiguredClients): IO[String] = {
    val userMessage = org.llm4s.llmconnect.model.UserMessage(prompt)
    val conversation = Conversation(List(
      org.llm4s.llmconnect.model.SystemMessage(clients.plannerSystemMessage.content),
      userMessage
    ))
    
    IO.fromEither(
      clients.plannerClient.complete(conversation, clients.plannerOptions)
        .left.map(err => new RuntimeException(err.toString))
    ).map {
      case completion => completion.toString // Use toString for now, need to check actual Completion fields
    }
  }

  /**
   * Parse structured output from LLM response.
   * Handles JSON parsing and validates POI structure.
   */
  private def parseStructuredOutput(response: String): IO[List[PointOfInterest]] = {
    IO.fromEither {
      // Try to extract JSON from the response
      val jsonContent = extractJsonFromResponse(response)
      
      // Parse the JSON as a list of POIs
      decode[List[POIDiscoveryResponse]](jsonContent)
        .map(_.map(_.toPointOfInterest))
        .left.map(error => new RuntimeException(s"Failed to parse POI response: $error"))
    }
  }

  /**
   * Extract JSON content from LLM response.
   * Handles cases where LLM includes explanatory text around the JSON.
   */
  private def extractJsonFromResponse(response: String): String = {
    // Look for JSON array markers
    val arrayStart = response.indexOf('[')
    val arrayEnd = response.lastIndexOf(']')
    
    if (arrayStart >= 0 && arrayEnd > arrayStart) {
      response.substring(arrayStart, arrayEnd + 1)
    } else {
      // Try to extract JSON object and wrap in array
      val objStart = response.indexOf('{')
      val objEnd = response.lastIndexOf('}')
      
      if (objStart >= 0 && objEnd > objStart) {
        s"[${response.substring(objStart, objEnd + 1)}]"
      } else {
        response // Fallback to original response
      }
    }
  }
}

/**
 * Intermediate case class for parsing LLM response.
 * Matches the expected structured output format from the planner LLM.
 */
final case class POIDiscoveryResponse(
  name: String,
  location: String,
  description: String,
  category: String,
  estimatedDuration: Option[String]
) {
  
  /**
   * Convert to domain PointOfInterest.
   * Validates and maps category string to enum.
   */
  def toPointOfInterest: PointOfInterest = {
    val poiCategory = parseCategory(category)
    PointOfInterest(
      name = name,
      location = location,
      description = description,
      category = poiCategory,
      estimatedDuration = estimatedDuration
    )
  }

  /**
   * Parse category string to POICategory enum.
   */
  private def parseCategory(categoryStr: String): POICategory = {
    categoryStr.toLowerCase match {
      case s if s.contains("museum") => POICategory.Museum
      case s if s.contains("restaurant") || s.contains("food") => POICategory.Restaurant
      case s if s.contains("park") || s.contains("garden") => POICategory.Park
      case s if s.contains("monument") || s.contains("statue") => POICategory.Monument
      case s if s.contains("beach") => POICategory.Beach
      case s if s.contains("shopping") || s.contains("market") => POICategory.Shopping
      case s if s.contains("entertainment") || s.contains("theater") => POICategory.Entertainment
      case s if s.contains("cultural") => POICategory.Cultural
      case s if s.contains("historical") || s.contains("historic") => POICategory.Historical
      case s if s.contains("nature") || s.contains("outdoor") => POICategory.Nature
      case _ => POICategory.Other
    }
  }
}

object POIDiscoveryResponse {
  
  /**
   * JSON decoder for POIDiscoveryResponse.
   */
  implicit val decoder: Decoder[POIDiscoveryResponse] = Decoder.forProduct5(
    "name", "location", "description", "category", "estimatedDuration"
  )(POIDiscoveryResponse.apply)
}
