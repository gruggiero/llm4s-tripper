package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import io.github.llm4s.tripper.workflow.WorkflowError
import org.typelevel.log4cats.Logger

/**
 * Request for travel plan generation.
 */
final case class RealPlanGenerationRequest(
  travelBrief: TravelBrief,
  travelers: List[Traveler],
  researchedPOIs: List[ResearchedPointOfInterest],
  preferences: PlanPreferences = PlanPreferences.default
)

final case class PlanPreferences(
  pacePreference: PacePreference = PacePreference.Moderate,
  mealInclusionLevel: MealInclusionLevel = MealInclusionLevel.MainMeals,
  transportPreference: TransportPreference = TransportPreference.Mixed
)

object PlanPreferences {
  val default: PlanPreferences = PlanPreferences()
}

sealed trait PacePreference
object PacePreference {
  case object Relaxed extends PacePreference
  case object Moderate extends PacePreference
  case object Intensive extends PacePreference
}

sealed trait MealInclusionLevel
object MealInclusionLevel {
  case object None extends MealInclusionLevel
  case object MainMeals extends MealInclusionLevel
  case object AllMeals extends MealInclusionLevel
}

sealed trait TransportPreference
object TransportPreference {
  case object Walking extends TransportPreference
  case object PublicTransport extends TransportPreference
  case object Mixed extends TransportPreference
}

/**
 * Response containing generated travel plan.
 */
final case class RealPlanGenerationResponse(
  proposedPlan: ProposedTravelPlan,
  generationTimestamp: Long
)

/**
 * Real travel plan generation step that uses LLM to create a detailed 
 * day-by-day itinerary based on researched POIs.
 *
 * This is a thin wrapper around TravelPlanGenerationService that integrates
 * with the workflow state management and provides proper error handling.
 */
object RealTravelPlanGenerationStep {

  /**
   * Create a real travel plan generation workflow step.
   *
   * @param llmClients Pre-configured LLM clients for plan generation
   * @param logger Logger for this step
   * @return Workflow function that generates travel plans using LLM
   */
  def apply(
    llmClients: ConfiguredClients,
    logger: Logger[IO]
  ): TravelPlanningState => IO[Either[WorkflowError, TravelPlanningState]] = { (state: TravelPlanningState) =>
    (for {
      _ <- logger.info(s"Starting real travel plan generation for ${state.travelBrief.map(_.to).getOrElse("unknown")}")
      
      // Extract required data from state
      travelBrief <- IO.fromOption(state.travelBrief)(
        WorkflowError.TravelPlanGenerationWorkflowError("Missing travel brief", new RuntimeException("No travel brief"))
      )
      
      poiFindings <- IO.fromOption(state.poiFindings)(
        WorkflowError.TravelPlanGenerationWorkflowError("Missing POI findings", new RuntimeException("No POI findings"))
      )
      
      // Build generation request (for reference and future extensibility)
      request = RealPlanGenerationRequest(
        travelBrief = travelBrief,
        travelers = state.travelers,
        researchedPOIs = poiFindings.findings
      )
      
      // Generate plan using LLM (uses existing TravelPlanGenerationService)
      result <- TravelPlanGenerationService.generateTravelPlan(
        request.travelBrief,
        state.travelers,
        poiFindings,
        llmClients
      )
      
      // Update state with proposed plan
      updatedState <- result match {
        case Right(proposedPlan) =>
          IO.pure(state.copy(proposedPlan = Some(proposedPlan)))
        case Left(error) =>
          IO.raiseError(new RuntimeException(s"Plan generation failed: $error"))
      }
      
      _ <- logger.info(s"Travel plan generated: ${updatedState.proposedPlan.map(_.days.length).getOrElse(0)} days planned")
      
    } yield Right(updatedState))
    .handleErrorWith { error =>
      IO.pure(Left(WorkflowError.TravelPlanGenerationWorkflowError(
        s"Travel plan generation failed: ${error.getMessage}",
        error
      )))
    }
  }

  /**
   * Helper method to build a generation request from workflow state.
   * Package-private for testing.
   */
  private[steps] def buildGenerationRequest(
    travelBrief: TravelBrief,
    travelers: List[Traveler],
    researchedPOIs: List[ResearchedPointOfInterest],
    preferences: PlanPreferences = PlanPreferences.default
  ): RealPlanGenerationRequest = {
    RealPlanGenerationRequest(
      travelBrief = travelBrief,
      travelers = travelers,
      researchedPOIs = researchedPOIs,
      preferences = preferences
    )
  }

  /**
   * Helper method to create a response from a proposed plan.
   * Package-private for testing.
   */
  private[steps] def createResponse(
    proposedPlan: ProposedTravelPlan
  ): RealPlanGenerationResponse = {
    RealPlanGenerationResponse(
      proposedPlan = proposedPlan,
      generationTimestamp = System.currentTimeMillis()
    )
  }
}
