package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import org.typelevel.log4cats.Logger

/**
 * WIO wrapper for RealTravelPlanGenerationStep.
 * Integrates real LLM-based travel plan generation with workflows4s.
 */
object RealTravelPlanGenerationWIOStep {

  /**
   * Create a WIO step that generates travel plans using real LLM.
   */
  def generatePlan(
    llmClients: ConfiguredClients,
    logger: Logger[IO]
  ): WIO[State, TravelPlanGenerationError, State] = {
    
    // Get the underlying real step function
    val realStep = RealTravelPlanGenerationStep(llmClients, logger)
    
    WIO.runIO[State] { (state: State) =>
      for {
        _ <- logger.info(s"[WIO] Starting real travel plan generation for workflow ${state.workflowId}")
        result <- realStep(state)
        event <- result match {
          case Right(newState) =>
            logger.info(s"[WIO] Real travel plan generation completed: ${newState.proposedPlan.map(_.days.length).getOrElse(0)} days") *>
            IO.pure(Event.PlanProposed(newState.proposedPlan.getOrElse(
              ProposedTravelPlan(days = List.empty, summary = "Default proposed plan", htmlContent = "<html>Default plan</html>")
            )))
          case Left(error) =>
            logger.error(s"[WIO] Real travel plan generation failed: ${error.message}") *>
            IO.pure(Event.ErrorOccurred(error.message))
        }
      } yield event
    }.handleEventWithError { (state, event) =>
      event match {
        case Event.PlanProposed(proposedPlan) =>
          Right(state.copy(proposedPlan = Some(proposedPlan)))
        case Event.ErrorOccurred(error) =>
          Left(TravelPlanGenerationError.InfrastructureError(error))
        case _ =>
          Left(TravelPlanGenerationError.InfrastructureError(s"Unexpected event: $event"))
      }
    }.named("Real Travel Plan Generation (LLM)")
  }
}
