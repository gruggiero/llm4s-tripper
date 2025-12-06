package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.mcp.MCPClientManagerLike
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import org.typelevel.log4cats.Logger

/**
 * WIO wrapper for RealAccommodationDiscoveryStep.
 * Integrates real MCP-based accommodation discovery with workflows4s.
 */
object RealAccommodationDiscoveryWIOStep {

  /**
   * Create a WIO step that discovers accommodations using real MCP OpenBnB.
   */
  def findAccommodations(
    mcpClientManager: MCPClientManagerLike,
    logger: Logger[IO]
  ): WIO[State, AccommodationDiscoveryError, State] = {
    
    // Get the underlying real step function
    val realStep = RealAccommodationDiscoveryStep(mcpClientManager, logger)
    
    WIO.runIO[State] { (state: State) =>
      for {
        _ <- logger.info(s"[WIO] Starting real accommodation discovery for workflow ${state.workflowId}")
        result <- realStep(state)
        event <- result match {
          case Right(newState) =>
            logger.info(s"[WIO] Real accommodation discovery completed: ${newState.accommodations.length} accommodations") *>
            IO.pure(Event.AccommodationsFound(newState.accommodations))
          case Left(error) =>
            logger.error(s"[WIO] Real accommodation discovery failed: ${error.message}") *>
            IO.pure(Event.ErrorOccurred(error.message))
        }
      } yield event
    }.handleEventWithError { (state, event) =>
      event match {
        case Event.AccommodationsFound(accommodations) =>
          Right(state.copy(accommodations = accommodations))
        case Event.ErrorOccurred(error) =>
          Left(AccommodationDiscoveryError.InfrastructureError(error))
        case _ =>
          Left(AccommodationDiscoveryError.InfrastructureError(s"Unexpected event: $event"))
      }
    }.named("Real Accommodation Discovery (MCP OpenBnB)")
  }
}
