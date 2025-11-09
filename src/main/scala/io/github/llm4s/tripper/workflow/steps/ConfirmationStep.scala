package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.logging.TripperLogger
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*

import scala.concurrent.duration.*

/**
 * User Confirmation Step implementation.
 * Waits for user confirmation of their travel brief with timeout handling.
 * Can be skipped conditionally when confirmation is not needed.
 */
object ConfirmationStep {

  /**
   * Default timeout for user confirmation (5 minutes).
   */
  val DEFAULT_TIMEOUT: FiniteDuration = 5.minutes

  /**
   * Create a confirmation step that waits for user input.
   * 
   * @return WIO step that handles user confirmation
   */
  def waitForConfirmation(): WIO[State, ConfirmationError, State] = {
    // Note: timeout parameter not yet implemented - will be added in future iteration
    WIO
      .handleSignal(ConfirmationSignal.Confirmation)
      .using[State]
      .withSideEffects { (state, request) =>
        for {
          logger <- TripperLogger.forWorkflow[IO]
          _ <- logger.info(s"Received confirmation request for workflow ${state.workflowId}: confirmed=${request.confirmed}")
        } yield createConfirmationEvent(request)
      }
      .handleEventWithError { (state, event) =>
        if (event.travelBrief.to.nonEmpty && event.travelBrief.from.nonEmpty) {
          if (event.confirmed) {
            Right(state.copy(travelBrief = Some(event.travelBrief)))
          } else {
            Left(ConfirmationError.ConfirmationRejected("User rejected confirmation"))
          }
        } else {
          Left(ConfirmationError.InvalidTravelBrief("Travel brief must have origin and destination"))
        }
      }
      .produceResponse { (_, event) => 
        createConfirmationResponseFromEvent(event)
      }
      .autoNamed
  }

  /**
   * Create a conditional confirmation step that can be skipped.
   * 
   * @return WIO step that conditionally waits for confirmation
   */
  def conditionalConfirmation(): WIO[State, ConfirmationError, State] = {
    // Note: conditional logic not yet implemented - will be added in future iteration
    WIO.pure.makeFrom[State]((state: State) => Right(state)).autoNamed
  }

  /**
   * Create a confirmation step that only runs if no travel brief exists.
   * This is the most common use case for the confirmation step.
   * 
   * @return WIO step that waits for confirmation only if needed
   */
  def confirmIfMissing(): WIO[State, ConfirmationError, State] = {
    // Note: conditional logic not yet implemented - will be added in future iteration
    waitForConfirmation()
  }

  /**
   * Create a confirmation response from the event.
   */
  private def createConfirmationResponseFromEvent(event: Event.UserConfirmed): ConfirmationSignal.ConfirmationResponse = {
    if (event.confirmed) {
      ConfirmationSignal.ConfirmationResponse(
        accepted = true,
        message = "Travel brief confirmed successfully",
        timestamp = java.time.Instant.now()
      )
    } else {
      ConfirmationSignal.ConfirmationResponse(
        accepted = false,
        message = "Travel brief was rejected by user",
        timestamp = java.time.Instant.now()
      )
    }
  }

  /**
   * Create a confirmation event from the request.
   */
  private def createConfirmationEvent(request: ConfirmationSignal.ConfirmationRequest): Event.UserConfirmed = {
    Event.UserConfirmed(request.travelBrief, request.confirmed)
  }
}

/**
 * Errors that can occur during the confirmation step.
 */
sealed trait ConfirmationError extends Throwable {
  def message: String
}

object ConfirmationError {

  /**
   * Confirmation timed out.
   */
  case class Timeout(message: String) extends ConfirmationError

  /**
   * Invalid travel brief provided.
   */
  case class InvalidTravelBrief(message: String) extends ConfirmationError

  /**
   * Confirmation was rejected by user.
   */
  case class ConfirmationRejected(message: String) extends ConfirmationError

  /**
   * Conditional confirmation was skipped.
   */
  case class ConditionalSkip(message: String) extends ConfirmationError
}
