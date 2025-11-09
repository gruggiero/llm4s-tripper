package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.logging.TripperLogger
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*

import scala.concurrent.duration.*
import retry.{RetryPolicies, retryingOnAllErrors}
import retry.RetryPolicy
import retry.RetryDetails

/**
 * POI Discovery Step implementation.
 * Uses WIO.runIO to call the planner LLM and discover points of interest.
 */
object POIDiscoveryStep {

  /**
   * Default timeout for POI discovery (2 minutes).
   */
  val DEFAULT_TIMEOUT: FiniteDuration = 2.minutes

  /**
   * Maximum retry attempts for POI discovery.
   */
  val MAX_RETRIES: Int = 3

  /**
   * Retry policy with exponential backoff for POI discovery.
   */
  val RETRY_POLICY: RetryPolicy[IO] = RetryPolicies.limitRetries[IO](MAX_RETRIES)
    .join(RetryPolicies.exponentialBackoff[IO](1.second))

  /**
   * Create a POI discovery step that calls the planner LLM.
   * 
   * @param clients Pre-configured LLM clients
   * @return WIO step that discovers POIs and updates state
   */
  def discoverPOIs(clients: ConfiguredClients): WIO[State, POIDiscoveryError, State] = {
    WIO.runIO[State] { (state: State) =>
      executePOIDiscoveryWithRetry(state, clients)
    }.handleEventWithError { (state, event) =>
      event match {
        case Event.POIsDiscovered(itineraryIdeas) =>
          Right(state.copy(itineraryIdeas = Some(itineraryIdeas)))
        case Event.ErrorOccurred(error) =>
          Left(POIDiscoveryError.LLMFailure(error))
        case _ =>
          Left(POIDiscoveryError.InfrastructureError(s"Unexpected event: $event"))
      }
    }.done
  }

  /**
   * Execute the POI discovery process with error handling and retries.
   */
  private def executePOIDiscoveryWithRetry(
    state: State,
    clients: ConfiguredClients
  ): IO[Event] = {
    retryingOnAllErrors(
      policy = RETRY_POLICY,
      onError = { (error: Throwable, details: RetryDetails) =>
        TripperLogger.forWorkflow[IO].flatMap { logger =>
          logger.warn(s"POI discovery failed, retrying: ${error.getMessage} (attempt: ${details.retriesSoFar})")
        }
      }
    ) {
      executePOIDiscovery(state, clients)
    }.handleErrorWith { error =>
      TripperLogger.forWorkflow[IO].flatMap { logger =>
        logger.error(s"POI discovery failed after all retries: ${error.getMessage}") *>
        IO.pure(Event.ErrorOccurred(s"Failed after all retries: ${error.getMessage}"))
      }
    }
  }

  /**
   * Execute POI discovery calling the LLM service.
   */
  private def executePOIDiscovery(
    state: State,
    clients: ConfiguredClients
  ): IO[Event] = {
    state.travelBrief match {
      case Some(travelBrief) =>
        // For now, use empty travelers list - this should be passed in or stored in state
        val travelers: List[Traveler] = List.empty
        
        for {
          logger <- TripperLogger.forWorkflow[IO]
          _ <- logger.info(s"Starting POI discovery for workflow ${state.workflowId}")
          
          result <- POIDiscoveryService.discoverPOIs(travelBrief, travelers, clients)
          
          event <- result match {
            case Right(pois) =>
              val warningLog = if (pois.length < 8) {
                logger.warn(s"Only ${pois.length} POIs discovered, expected 8-12")
              } else IO.unit
              
              val itineraryIdeas = ItineraryIdeas(
                pointsOfInterest = pois,
                overallTheme = Some(s"Curated POIs for ${travelBrief.to}")
              )
              
              warningLog *>
              logger.info(s"Successfully discovered ${pois.length} points of interest") *>
              IO.pure(Event.POIsDiscovered(itineraryIdeas))
            
            case Left(error) =>
              logger.error(s"POI discovery LLM call failed: $error") *>
              IO.raiseError(new RuntimeException(s"LLM failure: $error"))
          }
        } yield event
        
      case None =>
        IO.raiseError(new RuntimeException("Travel brief is required for POI discovery"))
    }
  }.handleErrorWith { error =>
    TripperLogger.forWorkflow[IO].flatMap { logger =>
      logger.error(s"POI discovery failed with infrastructure error: ${error.getMessage}") *>
      IO.pure(Event.ErrorOccurred(s"Infrastructure error: ${error.getMessage}"))
    }
  }
}

/**
 * Sealed trait for POI discovery errors.
 */
sealed trait POIDiscoveryError {
  def message: String
}

object POIDiscoveryError {

  /**
   * Required input data is missing.
   */
  case class MissingInput(message: String) extends POIDiscoveryError

  /**
   * LLM call failed.
   */
  case class LLMFailure(message: String) extends POIDiscoveryError

  /**
   * LLM output was invalid or couldn't be parsed.
   */
  case class InvalidOutput(message: String) extends POIDiscoveryError

  /**
   * Network or infrastructure error.
   */
  case class InfrastructureError(message: String) extends POIDiscoveryError
}
