package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import cats.implicits._
import io.circe.parser.decode
import io.circe.Decoder
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.logging.TripperLogger
import org.llm4s.llmconnect.model.Conversation

import scala.concurrent.duration.*

/**
 * Service for researching points of interest in parallel using the researcher LLM.
 * Implements semaphore-based concurrency control and proper error handling for individual failures.
 */
object POIResearchService {

  /**
   * Default timeout for individual POI research calls (3 minutes).
   */
  val DEFAULT_RESEARCH_TIMEOUT: FiniteDuration = 3.minutes

  /**
   * Maximum number of concurrent research operations.
   */
  val MAX_CONCURRENT_RESEARCH: Int = 12

  /**
   * Research multiple POIs in parallel with semaphore-based concurrency control.
   * 
   * @param pois List of points of interest to research
   * @param travelers List of travelers for context
   * @param clients Pre-configured LLM clients
   * @return IO containing either error message or list of research findings
   */
  def researchPOIs(
    pois: List[PointOfInterest],
    travelers: List[Traveler],
    clients: ConfiguredClients
  ): IO[Either[String, PointOfInterestFindings]] = {
    for {
      logger <- TripperLogger.forWorkflow[IO]
      _ <- logger.info(s"Starting parallel POI research for ${pois.length} POIs with max ${MAX_CONCURRENT_RESEARCH} concurrent operations")
      
      // Create semaphore for concurrency control
      semaphore <- cats.effect.std.Semaphore[IO](MAX_CONCURRENT_RESEARCH)
      
      // Research POIs in parallel with semaphore control
      results <- pois.parTraverse { poi =>
        researchPOIWithSemaphore(poi, travelers, clients, semaphore)
      }
      
      // Separate successful results from failures
      (failures, successes) = results.partitionEither(identity)
      
      // Log failures but continue with successful results
      _ <- if (failures.nonEmpty) {
        logger.warn(s"${failures.length} POIs failed to research: ${failures.mkString(", ")}")
      } else IO.unit
      
      _ <- logger.info(s"Successfully researched ${successes.length} out of ${pois.length} POIs")
      
    } yield PointOfInterestFindings(successes).asRight
  }.handleErrorWith { error =>
    TripperLogger.forWorkflow[IO].flatMap { logger =>
      logger.error(s"POI research service failed: ${error.getMessage}") *>
      IO.pure(s"POI research service failed: ${error.getMessage}".asLeft)
    }
  }

  /**
   * Research a single POI with semaphore permit management.
   * 
   * @param poi The point of interest to research
   * @param travelers List of travelers for context
   * @param clients Pre-configured LLM clients
   * @param semaphore Semaphore for concurrency control
   * @return IO containing Either error or successful research result
   */
  private def researchPOIWithSemaphore(
    poi: PointOfInterest,
    travelers: List[Traveler],
    clients: ConfiguredClients,
    semaphore: cats.effect.std.Semaphore[IO]
  ): IO[Either[String, ResearchedPointOfInterest]] = {
    // Acquire semaphore permit, execute research, then release permit automatically
    semaphore.permit.use { _ =>
      researchSinglePOI(poi, travelers, clients).attempt.map {
        case Right(result) => Right(result)
        case Left(error) => Left(s"Failed to research ${poi.name}: ${error.getMessage}")
      }
    }
  }

  /**
   * Research a single POI using the researcher LLM.
   * 
   * @param poi The point of interest to research
   * @param travelers List of travelers for context
   * @param clients Pre-configured LLM clients
   * @return IO containing either error message or researched POI
   */
  private def researchSinglePOI(
    poi: PointOfInterest,
    travelers: List[Traveler],
    clients: ConfiguredClients
  ): IO[ResearchedPointOfInterest] = {
    for {
      logger <- TripperLogger.forWorkflow[IO]
      _ <- logger.debug(s"Researching POI: ${poi.name}")
      
      prompt = POIResearchPrompt.buildPrompt(poi, travelers)
      _ <- logger.debug(s"Built research prompt for ${poi.name}")
      
      // Call researcher LLM with timeout
      result <- callResearcherLLM(prompt, clients).timeout(DEFAULT_RESEARCH_TIMEOUT)
      _ <- logger.debug(s"Received research response for ${poi.name}")
      
      // Parse structured output
      researchedPOI <- parseResearchResponse(result, poi)
      
      _ <- logger.debug(s"Successfully parsed research for ${poi.name}")
      
    } yield researchedPOI
  }.handleErrorWith { error =>
    TripperLogger.forWorkflow[IO].flatMap { logger =>
      logger.error(s"Research failed for ${poi.name}: ${error.getMessage}") *>
      IO.raiseError(new RuntimeException(s"Research failed for ${poi.name}: ${error.getMessage}"))
    }
  }

  /**
   * Call the researcher LLM with the research prompt.
   * 
   * @param prompt The research prompt
   * @param clients Pre-configured LLM clients
   * @return IO containing LLM response string
   */
  private def callResearcherLLM(prompt: String, clients: ConfiguredClients): IO[String] = {
    val userMessage = org.llm4s.llmconnect.model.UserMessage(prompt)
    val conversation = Conversation(List(
      org.llm4s.llmconnect.model.SystemMessage(POIResearchPrompt.getResearcherSystemMessage),
      userMessage
    ))
    
    IO.fromEither(
      clients.researcherClient.complete(conversation, clients.researcherOptions)
        .left.map(err => new RuntimeException(err.toString))
    ).map {
      case completion => completion.toString
    }
  }

  /**
   * Parse structured output from LLM research response.
   * 
   * @param response The LLM response string
   * @param originalPOI The original POI being researched
   * @return IO containing parsed ResearchedPointOfInterest
   */
  private def parseResearchResponse(response: String, originalPOI: PointOfInterest): IO[ResearchedPointOfInterest] = {
    IO.fromEither {
      // Extract JSON from response
      val jsonContent = extractJsonFromResponse(response)
      
      // Parse the JSON as research response
      decode[POIResearchResponse](jsonContent)
        .map(_.toResearchedPointOfInterest(originalPOI))
        .left.map(error => new RuntimeException(s"Failed to parse research response: $error"))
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
 * Intermediate case class for parsing LLM research response.
 * Matches the expected structured output format from the researcher LLM.
 */
final case class POIResearchResponse(
  research: String,
  links: List[LinkResponse],
  imageLinks: List[LinkResponse]
) {
  
  /**
   * Convert to domain ResearchedPointOfInterest.
   */
  def toResearchedPointOfInterest(originalPOI: PointOfInterest): ResearchedPointOfInterest = {
    ResearchedPointOfInterest(
      pointOfInterest = originalPOI,
      research = research,
      links = links.map(_.toInternetResource),
      imageLinks = imageLinks.map(_.toInternetResource)
    )
  }
}

/**
 * Intermediate case class for parsing link responses.
 */
final case class LinkResponse(
  url: String,
  title: Option[String],
  description: Option[String]
) {
  
  /**
   * Convert to domain InternetResource.
   */
  def toInternetResource: InternetResource = {
    InternetResource(
      url = url,
      title = title,
      description = description
    )
  }
}

object POIResearchResponse {
  
  /**
   * JSON decoder for POIResearchResponse.
   */
  implicit val decoder: Decoder[POIResearchResponse] = Decoder.forProduct3(
    "research", "links", "imageLinks"
  )(POIResearchResponse.apply)
}

object LinkResponse {
  
  /**
   * JSON decoder for LinkResponse.
   */
  implicit val decoder: Decoder[LinkResponse] = Decoder.forProduct3(
    "url", "title", "description"
  )(LinkResponse.apply)
}
