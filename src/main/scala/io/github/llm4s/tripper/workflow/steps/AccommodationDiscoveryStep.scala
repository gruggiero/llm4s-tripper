package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.logging.TripperLogger
import io.github.llm4s.tripper.mcp.{MCPToolRegistry, ToolRateLimiterConfig}
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*

import scala.concurrent.duration.*

/**
 * Accommodation discovery step that searches for accommodations across multiple locations.
 * Uses WIO.runIO pattern and implements parallel search for efficiency.
 * Phase 1: Mock accommodation provider, Phase 2: MCP Airbnb integration.
 */
object AccommodationDiscoveryStep {

  /**
   * Default timeout for accommodation discovery operations.
   */
  val DEFAULT_STEP_TIMEOUT: FiniteDuration = 10.minutes

  /**
   * Create an accommodation discovery step that searches for accommodations using MCP tools.
   * Replaces mock accommodation provider with real MCP Airbnb integration.
   * 
   * @param clients Pre-configured LLM clients for tool calling
   * @param mcpToolRegistry Registry for MCP accommodation tools (Airbnb, etc.)
   * @return WIO step that discovers accommodations and updates state
   */
  def discoverAccommodations(
    clients: ConfiguredClients,
    mcpToolRegistry: MCPToolRegistry
  ): WIO[State, AccommodationDiscoveryError, State] = {
    WIO.runIO[State] { (state: State) =>
      executeAccommodationDiscoveryWithMCPTools(state, clients, mcpToolRegistry)
    }.handleEventWithError { (state, event) =>
      event match {
        case Event.AccommodationsFound(stays) =>
          Right(state.copy(accommodations = stays, finalPlan = state.finalPlan))
        case Event.ErrorOccurred(error) =>
          Left(AccommodationDiscoveryError.InfrastructureError(error))
        case _ =>
          Left(AccommodationDiscoveryError.InfrastructureError(s"Unexpected event: $event"))
      }
    }.done
  }

  /**
   * Execute the MCP-enabled accommodation discovery process with timeout and error handling.
   * Attempts to use MCP accommodation tools with graceful fallback to mock provider.
   * 
   * @param state Current workflow state
   * @param clients Pre-configured LLM clients for tool calling
   * @param mcpToolRegistry Registry for MCP accommodation tools
   * @return IO containing the discovered accommodations event
   */
  private def executeAccommodationDiscoveryWithMCPTools(
    state: State,
    clients: ConfiguredClients,
    mcpToolRegistry: MCPToolRegistry
  ): IO[Event] = {
    state.proposedPlan match {
      case Some(proposedPlan) =>
        for {
          logger <- TripperLogger.forWorkflow[IO]
          _ <- logger.info(s"Starting MCP-enabled accommodation discovery for workflow ${state.workflowId}")
          
          // Extract unique locations and date ranges from the proposed plan
          searchRequests = extractSearchRequests(proposedPlan, state.travelers.length)
          _ <- logger.info(s"Searching accommodations for ${searchRequests.length} location(s)")
          
          // Attempt MCP-enabled search with fallback to mock
          toolRateLimiters <- ToolRateLimiterConfig.createDefaultToolLimiters
          accommodations <- AccommodationSearchService.searchAccommodationsWithMCPTools(
            searchRequests, 
            clients, 
            mcpToolRegistry,
            toolRateLimiters
          )
          _ <- logger.info(s"Found ${accommodations.length} accommodations")
          
          event = Event.AccommodationsFound(accommodations)
        } yield event
      case None =>
        IO.raiseError(new RuntimeException("No proposed plan available for MCP-enabled accommodation discovery"))
    }
  }

  /**
   * Extract unique accommodation search requests from the proposed travel plan.
   * Groups by location and date ranges to avoid duplicate searches.
   * 
   * @param proposedPlan The proposed travel plan with itinerary items
   * @param travelerCount Number of travelers to accommodate
   * @return List of unique accommodation search requests
   */
  private def extractSearchRequests(proposedPlan: ProposedTravelPlan, travelerCount: Int): List[AccommodationSearchRequest] = {
    val daysSorted = proposedPlan.days.sortBy(_.date)
    if (daysSorted.isEmpty) Nil
    else {
      val segments = daysSorted.foldLeft(List.empty[(String, java.time.LocalDate, java.time.LocalDate)]) { (acc, day) =>
        acc match {
          case (loc, start, end) :: rest if loc == day.locationAndCountry && (day.date.isEqual(end.plusDays(1)) || day.date.isEqual(end)) =>
            (loc, start, day.date) :: rest
          case segs =>
            (day.locationAndCountry, day.date, day.date) :: segs
        }
      }.reverse
      segments.map { case (location, start, end) =>
        AccommodationSearchRequest(
          location = location,
          checkIn = start,
          checkOut = end.plusDays(1),
          travelers = travelerCount
        )
      }
    }
  }
}

/**
 * Error types for accommodation discovery operations.
 */
sealed trait AccommodationDiscoveryError extends Throwable {
  def message: String
}

object AccommodationDiscoveryError {
  
  case class MissingInput(message: String) extends AccommodationDiscoveryError
  case class InfrastructureError(message: String) extends AccommodationDiscoveryError
  case class SearchFailure(message: String) extends AccommodationDiscoveryError
  case class TimeoutError(message: String) extends AccommodationDiscoveryError
  case class ProviderUnavailable(message: String) extends AccommodationDiscoveryError
  
  // Error message extraction
  implicit class ErrorOps(error: AccommodationDiscoveryError) {
    def getMessage: String = error.message
  }
}
