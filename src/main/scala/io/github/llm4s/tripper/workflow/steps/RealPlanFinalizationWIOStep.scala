package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import org.typelevel.log4cats.Logger

/**
 * WIO wrapper for RealPlanFinalizationStep.
 * Integrates real LLM-based plan finalization with workflows4s.
 */
object RealPlanFinalizationWIOStep {

  /**
   * Create a WIO step that finalizes travel plans using real LLM.
   */
  def finalizePlan(
    llmClients: ConfiguredClients,
    logger: Logger[IO]
  ): WIO[State, PlanFinalizationError, State] = {
    
    // Get the underlying real step function
    val realStep = RealPlanFinalizationStep(llmClients, logger)
    
    WIO.runIO[State] { (state: State) =>
      for {
        _ <- logger.info(s"[WIO] Starting real plan finalization for workflow ${state.workflowId}")
        result <- realStep(state)
        event <- result match {
          case Right(newState) =>
            logger.info(s"[WIO] Real plan finalization completed: final plan created") *>
            IO.pure(Event.PlanFinalized(newState.finalPlan.getOrElse(
              TravelPlan(
                days = List.empty,
                accommodations = List.empty,
                summary = "Default final plan",
                htmlContent = None
              )
            )))
          case Left(error) =>
            logger.error(s"[WIO] Real plan finalization failed: ${error.message}") *>
            IO.pure(Event.ErrorOccurred(error.message))
        }
      } yield event
    }.handleEventWithError { (state, event) =>
      event match {
        case Event.PlanFinalized(finalPlan) =>
          Right(state.copy(finalPlan = Some(finalPlan), completed = true))
        case Event.ErrorOccurred(error) =>
          Left(PlanFinalizationError.InfrastructureError(error))
        case _ =>
          Left(PlanFinalizationError.InfrastructureError(s"Unexpected event: $event"))
      }
    }.named("Real Plan Finalization (LLM)")
  }
}
