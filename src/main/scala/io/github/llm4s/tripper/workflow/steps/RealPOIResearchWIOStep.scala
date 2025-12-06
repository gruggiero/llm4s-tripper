package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.mcp.MCPClientManagerLike
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import org.typelevel.log4cats.Logger

/**
 * WIO wrapper for RealPOIResearchStep.
 * Integrates real LLM + MCP web search with workflows4s.
 */
object RealPOIResearchWIOStep {

  /**
   * Create a WIO step that researches POIs using real LLM and web search MCP.
   */
  def researchPOIs(
    llmClients: ConfiguredClients,
    mcpClientManager: MCPClientManagerLike,
    logger: Logger[IO]
  ): WIO[State, POIResearchError, State] = {
    
    // Get the underlying real step function
    val realStep = RealPOIResearchStep(llmClients, mcpClientManager, logger)
    
    WIO.runIO[State] { (state: State) =>
      for {
        _ <- logger.info(s"[WIO] Starting real POI research for workflow ${state.workflowId}")
        result <- realStep(state)
        event <- result match {
          case Right(newState) =>
            logger.info(s"[WIO] Real POI research completed: ${newState.poiFindings.map(_.findings.length).getOrElse(0)} findings") *>
            IO.pure(Event.AllPOIsResearched(newState.poiFindings.getOrElse(
              PointOfInterestFindings(findings = List.empty)
            )))
          case Left(error) =>
            logger.error(s"[WIO] Real POI research failed: ${error.message}") *>
            IO.pure(Event.ErrorOccurred(error.message))
        }
      } yield event
    }.handleEventWithError { (state, event) =>
      event match {
        case Event.AllPOIsResearched(poiFindings) =>
          Right(state.copy(poiFindings = Some(poiFindings)))
        case Event.ErrorOccurred(error) =>
          Left(POIResearchError.InfrastructureError(error))
        case _ =>
          Left(POIResearchError.InfrastructureError(s"Unexpected event: $event"))
      }
    }.named("Real POI Research (LLM + Web Search MCP)")
  }
}
