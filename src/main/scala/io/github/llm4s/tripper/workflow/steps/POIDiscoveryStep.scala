package io.github.llm4s.tripper.workflow.steps

import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*

import scala.concurrent.duration.*

/**
 * POI Discovery Step implementation.
 * Uses WIO.runIO to call the planner LLM and discover points of interest.
 */
object POIDiscoveryStep {

  /**
   * Default timeout for POI discovery (2 minutes).
   */
  val DEFAULT_TIMEOUT: FiniteDuration = 2.minutes

  /**
   * Maximum retry attempts for POI discovery.
   */
  val MAX_RETRIES: Int = 3

  /**
   * Create a POI discovery step that calls the planner LLM.
   * 
   * @param clients Pre-configured LLM clients
   * @param timeout Duration to wait for the LLM call
   * @return WIO step that discovers POIs and updates state
   */
  def discoverPOIs(): WIO[State, POIDiscoveryError, State] = {
    WIO.pure.makeFrom((state: State) => executePOIDiscovery(state)).autoNamed
  }

  /**
   * Execute the POI discovery process with error handling and retries.
   */
  private def executePOIDiscovery(
    state: State
  ): Either[POIDiscoveryError, State] = {
    // For now, return a simple success case
    // In a real implementation, this would execute the IO operations
    state.travelBrief match {
      case Some(travelBrief) =>
        val mockPOIs = List(
          PointOfInterest("Test Museum", "Test Location", "Test Description", POICategory.Museum, Some("2 hours")),
          PointOfInterest("Test Restaurant", "Test Location", "Test Description", POICategory.Restaurant, Some("1 hour"))
        )
        val itineraryIdeas = ItineraryIdeas(
          pointsOfInterest = mockPOIs,
          overallTheme = Some(s"Curated POIs for ${travelBrief.to}")
        )
        Right(state.copy(itineraryIdeas = Some(itineraryIdeas)))
      case None =>
        Left(POIDiscoveryError.MissingInput("Travel brief is required for POI discovery"))
    }
  }
}

/**
 * Sealed trait for POI discovery errors.
 */
sealed trait POIDiscoveryError {
  def message: String
}

object POIDiscoveryError {

  /**
   * Required input data is missing.
   */
  case class MissingInput(message: String) extends POIDiscoveryError

  /**
   * LLM call failed.
   */
  case class LLMFailure(message: String) extends POIDiscoveryError

  /**
   * LLM output was invalid or couldn't be parsed.
   */
  case class InvalidOutput(message: String) extends POIDiscoveryError

  /**
   * Network or infrastructure error.
   */
  case class InfrastructureError(message: String) extends POIDiscoveryError
}
