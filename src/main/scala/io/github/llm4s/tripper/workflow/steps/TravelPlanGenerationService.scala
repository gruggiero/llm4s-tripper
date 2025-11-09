package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import cats.syntax.either._
import io.circe.parser.decode
import io.circe.Decoder
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.logging.TripperLogger
import org.llm4s.llmconnect.model.Conversation

import scala.concurrent.duration.*

/**
 * Service for generating comprehensive travel plans using the planner LLM.
 * Handles prompt building, LLM communication, structured output parsing, and validation.
 */
object TravelPlanGenerationService {

  /**
   * Default timeout for travel plan generation (5 minutes).
   */
  val DEFAULT_GENERATION_TIMEOUT: FiniteDuration = 5.minutes

  /**
   * Generate a comprehensive travel plan based on brief, travelers, and POI research.
   * 
   * @param travelBrief The user's travel brief with dates and preferences
   * @param travelers List of travelers with their interests and needs
   * @param poiFindings Detailed research findings for all POIs
   * @param clients Pre-configured LLM clients
   * @return IO containing either error message or validated proposed travel plan
   */
  def generateTravelPlan(
    travelBrief: TravelBrief,
    travelers: List[Traveler],
    poiFindings: PointOfInterestFindings,
    clients: ConfiguredClients
  ): IO[Either[String, ProposedTravelPlan]] = {
    for {
      logger <- TripperLogger.forWorkflow[IO]
      _ <- logger.info("Starting travel plan generation")
      
      prompt = PlanGenerationPrompt.buildPrompt(travelBrief, travelers, poiFindings)
      _ <- logger.debug(s"Built travel plan generation prompt: ${prompt.take(200)}...")
      
      result <- callPlannerLLM(prompt, clients).timeout(DEFAULT_GENERATION_TIMEOUT)
      _ <- logger.debug("Received response from planner LLM")
      
      plan <- parseStructuredOutput(result)
      _ <- logger.info(s"Successfully parsed travel plan with ${plan.days.length} days")
      
      // Validate the generated plan
      validationResult <- PlanValidator.validatePlan(plan, travelBrief, poiFindings)
      
      _ <- validationResult match {
        case Right(()) =>
          logger.info("Travel plan validation passed") *> IO.pure(plan.asRight)
        case Left(error) =>
          logger.error(s"Travel plan validation failed: $error") *>
          IO.pure(error.asLeft)
      }
      
    } yield plan.asRight
  }.handleErrorWith { error =>
    TripperLogger.forWorkflow[IO].flatMap { logger =>
      logger.error(s"Travel plan generation failed: ${error.getMessage}") *>
      IO.pure(s"Travel plan generation failed: ${error.getMessage}".asLeft)
    }
  }

  /**
   * Call the planner LLM with higher token limit for comprehensive plan generation.
   * 
   * @param prompt The comprehensive generation prompt
   * @param clients Pre-configured LLM clients
   * @return IO containing LLM response string
   */
  private def callPlannerLLM(prompt: String, clients: ConfiguredClients): IO[String] = {
    val userMessage = org.llm4s.llmconnect.model.UserMessage(prompt)
    val conversation = Conversation(List(
      org.llm4s.llmconnect.model.SystemMessage(PlanGenerationPrompt.getPlannerSystemMessage),
      userMessage
    ))
    
    // Use higher token limit for travel plan generation as required by implementation plan
    val enhancedOptions = clients.plannerOptions.copy(
      maxTokens = Some(clients.plannerOptions.maxTokens.getOrElse(4096) * 2) // Double the default token limit
    )
    
    IO.fromEither(
      clients.plannerClient.complete(conversation, enhancedOptions)
        .left.map(err => new RuntimeException(err.toString))
    ).map {
      case completion => completion.toString
    }
  }

  /**
   * Parse structured output from LLM response.
   * 
   * @param response The LLM response string
   * @return IO containing parsed ProposedTravelPlan
   */
  private def parseStructuredOutput(response: String): IO[ProposedTravelPlan] = {
    IO.fromEither {
      // Extract JSON from response
      val jsonContent = extractJsonFromResponse(response)
      
      // Parse the JSON as travel plan response
      decode[TravelPlanGenerationResponse](jsonContent)
        .map(_.toProposedTravelPlan)
        .left.map(error => new RuntimeException(s"Failed to parse travel plan response: $error"))
    }
  }

  /**
   * Extract JSON content from LLM response.
   * Handles cases where LLM includes explanatory text around the JSON.
   * 
   * @param response The raw LLM response
   * @return Extracted JSON string
   */
  private def extractJsonFromResponse(response: String): String = {
    // Look for JSON object markers
    val objStart = response.indexOf('{')
    val objEnd = response.lastIndexOf('}')
    
    if (objStart >= 0 && objEnd > objStart) {
      response.substring(objStart, objEnd + 1)
    } else {
      response // Fallback to original response
    }
  }
}

/**
 * Intermediate case class for parsing LLM travel plan response.
 * Matches the expected structured output format from the planner LLM.
 */
final case class TravelPlanGenerationResponse(
  summary: String,
  days: List[DayResponse]
) {
  
  /**
   * Convert to domain ProposedTravelPlan.
   */
  def toProposedTravelPlan: ProposedTravelPlan = {
    ProposedTravelPlan(
      days = days.map(_.toDay),
      summary = summary,
      htmlContent = generateBasicHtml(summary, days)
    )
  }

  /**
   * Generate basic HTML content for the plan.
   */
  private def generateBasicHtml(summary: String, days: List[DayResponse]): String = {
    val daysHtml = days.map { day =>
      val activitiesHtml = day.activities.map { activity =>
        s"""        <li>
           |          <strong>${activity.time.getOrElse("All day")}</strong> - ${activity.name}<br>
           |          <em>${activity.location}</em><br>
           |          ${activity.description}
           |        </li>""".stripMargin
      }.mkString("\n")
      
      s"""      <div class="day">
         |        <h3>Day ${day.date} - ${day.locationAndCountry}</h3>
         |        <ul>
         |$activitiesHtml
         |        </ul>
         |        ${day.notes.map(n => s"<p><em>Note: $n</em></p>").getOrElse("")}
         |      </div>""".stripMargin
    }.mkString("\n")
    
    s"""    <div class="travel-plan">
       |      <h2>Travel Plan</h2>
       |      <p><strong>${summary}</strong></p>
       |$daysHtml
       |    </div>""".stripMargin
  }
}

/**
 * Intermediate case class for parsing day responses.
 */
final case class DayResponse(
  date: String,
  locationAndCountry: String,
  activities: List[ActivityResponse],
  notes: Option[String]
) {
  
  /**
   * Convert to domain Day.
   */
  def toDay: Day = {
    Day(
      date = java.time.LocalDate.parse(date),
      locationAndCountry = locationAndCountry,
      activities = activities.map(_.toActivity),
      notes = notes
    )
  }
}

/**
 * Intermediate case class for parsing activity responses.
 */
final case class ActivityResponse(
  time: Option[String],
  name: String,
  description: String,
  location: String,
  pointOfInterest: Option[POIResponse]
) {
  
  /**
   * Convert to domain Activity.
   */
  def toActivity: Activity = {
    Activity(
      time = time,
      name = name,
      description = description,
      location = location,
      pointOfInterest = pointOfInterest.map(_.toPointOfInterest)
    )
  }
}

/**
 * Intermediate case class for parsing POI responses.
 */
final case class POIResponse(
  name: String,
  location: String,
  description: String,
  category: String,
  estimatedDuration: Option[String]
) {
  
  /**
   * Convert to domain PointOfInterest.
   */
  def toPointOfInterest: PointOfInterest = {
    PointOfInterest(
      name = name,
      location = location,
      description = description,
      category = parseCategory(category),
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

// JSON decoders for the response types
object TravelPlanGenerationResponse {
  implicit val poiResponseDecoder: Decoder[POIResponse] = Decoder.forProduct5(
    "name", "location", "description", "category", "estimatedDuration"
  )(POIResponse.apply)
  
  implicit lazy val activityResponseDecoder: Decoder[ActivityResponse] = Decoder.forProduct5(
    "time", "name", "description", "location", "pointOfInterest"
  )(ActivityResponse.apply)
  
  implicit val dayResponseDecoder: Decoder[DayResponse] = Decoder.forProduct4(
    "date", "locationAndCountry", "activities", "notes"
  )(DayResponse.apply)
  
  implicit val decoder: Decoder[TravelPlanGenerationResponse] = Decoder.forProduct2(
    "summary", "days"
  )(TravelPlanGenerationResponse.apply)
}
