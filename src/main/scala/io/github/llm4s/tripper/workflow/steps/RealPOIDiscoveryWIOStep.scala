package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.mcp.MCPClientManagerLike
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import org.typelevel.log4cats.Logger

/**
 * WIO wrapper for RealPOIDiscoveryStep.
 * Integrates real MCP-based POI discovery with workflows4s.
 * 
 * Reference: workflows4s-core-api.md Section 2.3 (RunIO Builder)
 */
object RealPOIDiscoveryWIOStep {

  /**
   * Create a WIO step that discovers POIs using real MCP Google Maps.
   */
  def discoverPOIs(
    mcpClientManager: MCPClientManagerLike,
    logger: Logger[IO]
  ): WIO[State, POIDiscoveryError, State] = {
    
    // Get the underlying real step function
    val realStep = RealPOIDiscoveryStep(mcpClientManager, logger)
    
    WIO.runIO[State] { (state: State) =>
      for {
        _ <- logger.info(s"[WIO] Starting real POI discovery for workflow ${state.workflowId}")
        result <- realStep(state)
        event <- result match {
          case Right(newState) =>
            logger.info(s"[WIO] Real POI discovery completed: ${newState.itineraryIdeas.map(_.pointsOfInterest.length).getOrElse(0)} POIs") *>
            IO.pure(Event.POIsDiscovered(newState.itineraryIdeas.getOrElse(
              ItineraryIdeas(pointsOfInterest = List.empty, overallTheme = None)
            )))
          case Left(error) =>
            logger.error(s"[WIO] Real POI discovery failed: ${error.message}") *>
            IO.pure(Event.ErrorOccurred(error.message))
        }
      } yield event
    }.handleEventWithError { (state, event) =>
      event match {
        case Event.POIsDiscovered(itineraryIdeas) =>
          Right(state.copy(itineraryIdeas = Some(itineraryIdeas)))
        case Event.ErrorOccurred(error) =>
          Left(POIDiscoveryError.InfrastructureError(error))
        case _ =>
          Left(POIDiscoveryError.InfrastructureError(s"Unexpected event: $event"))
      }
    }.named("Real POI Discovery (MCP Google Maps)")
  }
}
