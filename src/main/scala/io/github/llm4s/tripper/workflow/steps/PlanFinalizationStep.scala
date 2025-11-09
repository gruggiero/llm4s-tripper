package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.logging.TripperLogger
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*

import java.time.LocalDateTime
import scala.concurrent.duration.*

/**
 * Plan finalization step that combines proposed plan with accommodations
 * and generates formatted output with metadata.
 * Uses WIO.runIO pattern and marks the workflow as complete.
 */
object PlanFinalizationStep {

  /**
   * Default timeout for plan finalization operations.
   */
  val DEFAULT_STEP_TIMEOUT: FiniteDuration = 3.minutes

  /**
   * Create a plan finalization step that combines all outputs and marks workflow complete.
   * 
   * @param clients Pre-configured LLM clients (not used in finalization but kept for consistency)
   * @return WIO step that finalizes the plan and updates state
   */
  def finalizePlan(clients: ConfiguredClients): WIO[State, PlanFinalizationError, State] = {
    // clients parameter will be used for future enhancements (e.g., additional formatting)
    val _ = clients // Suppress unused parameter warning
    
    WIO.runIO[State] { (state: State) =>
      executePlanFinalization(state)
    }.handleEventWithError { (state, event) =>
      event match {
        case Event.PlanFinalized(finalPlan) =>
          Right(state.copy(finalPlan = Some(finalPlan)))
        case Event.ErrorOccurred(error) =>
          Left(PlanFinalizationError.InfrastructureError(error))
        case _ =>
          Left(PlanFinalizationError.InfrastructureError(s"Unexpected event: $event"))
      }
    }.done
  }

  /**
   * Execute the plan finalization process with metadata and formatted output.
   * 
   * @param state Current workflow state
   * @return IO containing the finalized plan event
   */
  private def executePlanFinalization(state: State): IO[Event] = {
    (state.proposedPlan, state.accommodations) match {
      case (Some(proposedPlan), accommodations) =>
        for {
          logger <- TripperLogger.forWorkflow[IO]
          _ <- IO.delay(LocalDateTime.now()) // Generate timestamp for metadata
          
          _ <- logger.info(s"Starting plan finalization for workflow ${state.workflowId}")
          
          // Combine proposed plan with accommodations to create final travel plan
          finalPlan = createFinalTravelPlan(proposedPlan, accommodations)
          
          _ <- logger.info(s"Finalized travel plan with ${finalPlan.days.length} days and ${finalPlan.accommodations.length} accommodations")
          
          event = Event.PlanFinalized(finalPlan)
        } yield event
      case (None, _) =>
        IO.raiseError(new RuntimeException("No proposed plan available for finalization"))
    }
  }

  /**
   * Create the final travel plan by combining proposed plan with accommodations.
   * 
   * @param proposedPlan The proposed travel plan from Task 3.4
   * @param accommodations The list of accommodations from Task 3.5
   * @return Complete TravelPlan with all components
   */
  private def createFinalTravelPlan(
    proposedPlan: ProposedTravelPlan,
    accommodations: List[Stay]
  ): TravelPlan = {
    // Use existing HTML content from proposed plan, wrapped in Option
    val htmlContent = Some(proposedPlan.htmlContent)
    
    TravelPlan(
      days = proposedPlan.days,
      accommodations = accommodations,
      summary = proposedPlan.summary,
      htmlContent = htmlContent
    )
  }

  /**
   * Generate formatted text output for the finalized plan.
   * 
   * @param travelPlan The finalized travel plan
   * @param workflowId The workflow identifier
   * @return Formatted text output with metadata
   */
  def generateFormattedText(travelPlan: TravelPlan, workflowId: String): String = {
    val timestamp = LocalDateTime.now()
    OutputFormatter.formatAsText(travelPlan, workflowId, timestamp)
  }

  /**
   * Generate formatted HTML output for the finalized plan.
   * 
   * @param travelPlan The finalized travel plan
   * @param workflowId The workflow identifier
   * @return Formatted HTML output with metadata
   */
  def generateFormattedHtml(travelPlan: TravelPlan, workflowId: String): String = {
    val timestamp = LocalDateTime.now()
    OutputFormatter.formatAsHtml(travelPlan, workflowId, timestamp)
  }
}

/**
 * Error types for plan finalization operations.
 */
sealed trait PlanFinalizationError extends Throwable {
  def message: String
}

object PlanFinalizationError {
  
  case class MissingInput(message: String) extends PlanFinalizationError
  case class InfrastructureError(message: String) extends PlanFinalizationError
  case class FormattingError(message: String) extends PlanFinalizationError
  case class TimeoutError(message: String) extends PlanFinalizationError
  
  // Error message extraction
  implicit class ErrorOps(error: PlanFinalizationError) {
    def getMessage: String = error.message
  }
}
