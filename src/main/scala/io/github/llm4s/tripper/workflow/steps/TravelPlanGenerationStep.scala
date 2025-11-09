package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.logging.TripperLogger
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*

import scala.concurrent.duration.*

/**
 * Travel Plan Generation Step implementation.
 * Uses WIO.runIO to generate comprehensive travel plans incorporating researched POIs.
 * Implements timeout handling, error management, and proper event generation.
 */
object TravelPlanGenerationStep {

  /**
   * Default timeout for the travel plan generation step (8 minutes).
   * This allows time for comprehensive prompt processing and LLM response generation.
   */
  val DEFAULT_STEP_TIMEOUT: FiniteDuration = 8.minutes

  /**
   * Create a travel plan generation step that calls the planner LLM.
   * 
   * @param clients Pre-configured LLM clients
   * @return WIO step that generates travel plan and updates state
   */
  def generateTravelPlan(clients: ConfiguredClients): WIO[State, TravelPlanGenerationError, State] = {
    WIO.runIO[State] { (state: State) =>
      executeTravelPlanGenerationWithTimeout(state, clients)
    }.handleEventWithError { (state, event) =>
      event match {
        case Event.PlanProposed(proposedPlan) =>
          Right(state.copy(proposedPlan = Some(proposedPlan), finalPlan = state.finalPlan))
        case Event.ErrorOccurred(error) =>
          Left(TravelPlanGenerationError.InfrastructureError(error))
        case _ =>
          Left(TravelPlanGenerationError.InfrastructureError(s"Unexpected event: $event"))
      }
    }.done
  }

  /**
   * Execute the travel plan generation process with timeout and error handling.
   */
  private def executeTravelPlanGenerationWithTimeout(
    state: State,
    clients: ConfiguredClients
  ): IO[Event] = {
    executeTravelPlanGeneration(state, clients)
      .timeout(DEFAULT_STEP_TIMEOUT)
      .handleErrorWith { error =>
        TripperLogger.forWorkflow[IO].flatMap { logger =>
          logger.error(s"Travel plan generation step timed out or failed: ${error.getMessage}") *>
          IO.pure(Event.ErrorOccurred(s"Travel plan generation step failed: ${error.getMessage}"))
        }
      }
  }

  /**
   * Execute travel plan generation by calling the generation service.
   */
  private def executeTravelPlanGeneration(
    state: State,
    clients: ConfiguredClients
  ): IO[Event] = {
    (state.travelBrief, state.poiFindings) match {
      case (Some(travelBrief), Some(poiFindings)) =>
        val travelers = state.travelers
        
        for {
          logger <- TripperLogger.forWorkflow[IO]
          _ <- logger.info(s"Starting travel plan generation step for workflow ${state.workflowId}")
          
          result <- TravelPlanGenerationService.generateTravelPlan(
            travelBrief, travelers, poiFindings, clients
          )
          
          event <- result match {
            case Right(proposedPlan) =>
              logger.info(s"Successfully generated travel plan: ${proposedPlan.days.length} days") *>
              IO.pure(Event.PlanProposed(proposedPlan))
            
            case Left(error) =>
              logger.error(s"Travel plan generation service failed: $error") *>
              IO.raiseError(new RuntimeException(s"Generation service failure: $error"))
          }
        } yield event
        
      case (None, _) =>
        IO.raiseError(new RuntimeException("Travel brief is required for travel plan generation"))
      case (_, None) =>
        IO.raiseError(new RuntimeException("POI findings are required for travel plan generation"))
    }
  }
}

/**
 * Sealed trait for travel plan generation errors.
 */
sealed trait TravelPlanGenerationError {
  def message: String
}

object TravelPlanGenerationError {

  /**
   * Required input data is missing.
   */
  case class MissingInput(message: String) extends TravelPlanGenerationError

  /**
   * LLM call failed.
   */
  case class LLMFailure(message: String) extends TravelPlanGenerationError

  /**
   * LLM output was invalid or couldn't be parsed.
   */
  case class InvalidOutput(message: String) extends TravelPlanGenerationError

  /**
   * Plan validation failed.
   */
  case class ValidationFailure(message: String) extends TravelPlanGenerationError

  /**
   * Network or infrastructure error.
   */
  case class InfrastructureError(message: String) extends TravelPlanGenerationError

  /**
   * Timeout occurred during generation.
   */
  case class TimeoutError(message: String) extends TravelPlanGenerationError

  /**
   * Date coverage error.
   */
  case class DateCoverageError(message: String) extends TravelPlanGenerationError

  /**
   * Activity distribution error.
   */
  case class ActivityDistributionError(message: String) extends TravelPlanGenerationError

  /**
   * POI incorporation error.
   */
  case class POIIncorporationError(message: String) extends TravelPlanGenerationError

  /**
   * Geographic consistency error.
   */
  case class GeographicConsistencyError(message: String) extends TravelPlanGenerationError
}
