package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.logging.TripperLogger
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*

import scala.concurrent.duration.*

/**
 * Accommodation discovery step that searches for accommodations across multiple locations.
 * Uses WIO.runIO pattern and implements parallel search for efficiency.
 * Phase 1: Mock accommodation provider, Phase 2: MCP Airbnb integration (future).
 */
object AccommodationDiscoveryStep {

  /**
   * Default timeout for accommodation discovery operations.
   */
  val DEFAULT_STEP_TIMEOUT: FiniteDuration = 5.minutes

  /**
   * Create an accommodation discovery step that searches for accommodations.
   * 
   * @param clients Pre-configured LLM clients (not used in mock phase but kept for consistency)
   * @return WIO step that discovers accommodations and updates state
   */
  def discoverAccommodations(clients: ConfiguredClients): WIO[State, AccommodationDiscoveryError, State] = {
    // clients parameter will be used in Phase 2 for MCP Airbnb integration
    val _ = clients // Suppress unused parameter warning
    
    WIO.runIO[State] { (state: State) =>
      executeAccommodationDiscovery(state)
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
   * Execute the accommodation discovery process with timeout and error handling.
   * 
   * @param state Current workflow state
   * @return IO containing the discovered accommodations event
   */
  private def executeAccommodationDiscovery(state: State): IO[Event] = {
    state.proposedPlan match {
      case Some(proposedPlan) =>
        for {
          logger <- TripperLogger.forWorkflow[IO]
          _ <- logger.info(s"Starting accommodation discovery for workflow ${state.workflowId}")
          
          // Extract unique locations and date ranges from the proposed plan
          searchRequests = extractSearchRequests(proposedPlan, state.travelers.length)
          _ <- logger.info(s"Searching accommodations for ${searchRequests.length} location(s)")
          
          // Perform parallel search
          accommodations <- MockAccommodationProvider.searchAccommodationsParallel(searchRequests)
          _ <- logger.info(s"Found ${accommodations.length} accommodations")
          
          event = Event.AccommodationsFound(accommodations)
        } yield event
      case None =>
        IO.raiseError(new RuntimeException("No proposed plan available for accommodation discovery"))
    }
  }

  /**
   * Extract unique accommodation search requests from the proposed travel plan.
   * Groups by location and date ranges to avoid duplicate searches.
   * 
   * @param proposedPlan The travel plan containing days and locations
   * @param travelerCount Number of travelers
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
