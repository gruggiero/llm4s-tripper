package io.github.llm4s.tripper.workflow

import io.github.llm4s.tripper.domain.*
import workflows4s.wio.WorkflowContext
import java.time.LocalDateTime

/**
 * Workflow context for the travel planning system.
 * Defines the state and events that drive the travel planning workflow.
 */
object TravelPlanningWorkflowContext extends WorkflowContext { ctx =>

  /**
   * Comprehensive state representing the travel planning workflow.
   * Uses Option types to represent progressive state building throughout the workflow.
   */
  final case class TravelPlanningState(
    // Workflow metadata for observability and debugging
    workflowId: String,
    startTime: LocalDateTime,
    
    // Input data
    travelBrief: Option[TravelBrief],
    
    // Progressive workflow data
    itineraryIdeas: Option[ItineraryIdeas],
    poiFindings: Option[PointOfInterestFindings],
    proposedPlan: Option[ProposedTravelPlan],
    accommodations: List[Stay],
    finalPlan: Option[TravelPlan],
    
    // Error handling and tracking
    errors: List[String],
    completed: Boolean
  )

  // Type alias for workflows4s compatibility
  type State = TravelPlanningState

  /**
   * Events that drive state transitions in the travel planning workflow.
   * Each event represents a significant milestone or change in the workflow.
   */
  sealed trait Event

  object Event {
    
    /**
     * User has responded to their travel brief confirmation.
     * This event captures the user's decision (confirm or reject).
     */
    final case class UserConfirmed(travelBrief: TravelBrief, confirmed: Boolean) extends Event

    /**
     * POI discovery phase completed with itinerary ideas.
     */
    final case class POIsDiscovered(itineraryIdeas: ItineraryIdeas) extends Event

    /**
     * Research phase completed with detailed POI findings.
     */
    final case class AllPOIsResearched(poiFindings: PointOfInterestFindings) extends Event

    /**
     * Initial travel plan has been proposed (before accommodations).
     */
    final case class PlanProposed(proposedPlan: ProposedTravelPlan) extends Event

    /**
     * Accommodation search completed with available stays.
     */
    final case class AccommodationsFound(accommodations: List[Stay]) extends Event

    /**
     * Final travel plan has been created and is ready.
     */
    final case class PlanFinalized(finalPlan: TravelPlan) extends Event

    /**
     * An error occurred during workflow execution.
     */
    final case class ErrorOccurred(error: String) extends Event

    /**
     * Workflow was reset or cleared.
     */
    final case class WorkflowReset(reason: String) extends Event
  }

  // Type aliases for convenience and type safety
  type WIO[-In, +Err, +Out <: State] = workflows4s.wio.WIO[In, Err, Out, Ctx]
  type Initial = WIO.Initial
  type Draft = WIO.Draft

  /**
   * Create an initial state for a new workflow.
   */
  def initialState(workflowId: String): State = {
    TravelPlanningState(
      workflowId = workflowId,
      startTime = LocalDateTime.now(),
      travelBrief = None,
      itineraryIdeas = None,
      poiFindings = None,
      proposedPlan = None,
      accommodations = List.empty,
      finalPlan = None,
      errors = List.empty,
      completed = false
    )
  }

  /**
   * Apply an event to a state to produce a new state.
   * This is the core state transition logic.
   */
  def applyEvent(state: State, event: Event): State = {
    event match {
      case Event.UserConfirmed(brief, confirmed) =>
        if (confirmed) {
          state.copy(
            workflowId = state.workflowId,
            startTime = state.startTime,
            travelBrief = Some(brief),
            itineraryIdeas = state.itineraryIdeas,
            poiFindings = state.poiFindings,
            proposedPlan = state.proposedPlan,
            accommodations = state.accommodations,
            finalPlan = state.finalPlan,
            errors = List.empty // Clear errors on new user input
          )
        } else {
          state.copy(
            workflowId = state.workflowId,
            startTime = state.startTime,
            travelBrief = state.travelBrief,
            itineraryIdeas = state.itineraryIdeas,
            poiFindings = state.poiFindings,
            proposedPlan = state.proposedPlan,
            accommodations = state.accommodations,
            finalPlan = state.finalPlan,
            errors = List("User rejected confirmation") ++ state.errors
          )
        }

      case Event.POIsDiscovered(ideas) =>
        state.copy(
          workflowId = state.workflowId,
          startTime = state.startTime,
          travelBrief = state.travelBrief,
          itineraryIdeas = Some(ideas),
          poiFindings = state.poiFindings,
          proposedPlan = state.proposedPlan,
          accommodations = state.accommodations,
          finalPlan = state.finalPlan,
          errors = state.errors
        )

      case Event.AllPOIsResearched(findings) =>
        state.copy(
          workflowId = state.workflowId,
          startTime = state.startTime,
          travelBrief = state.travelBrief,
          itineraryIdeas = state.itineraryIdeas,
          poiFindings = Some(findings),
          proposedPlan = state.proposedPlan,
          accommodations = state.accommodations,
          finalPlan = state.finalPlan,
          errors = state.errors
        )

      case Event.PlanProposed(plan) =>
        state.copy(
          workflowId = state.workflowId,
          startTime = state.startTime,
          travelBrief = state.travelBrief,
          itineraryIdeas = state.itineraryIdeas,
          poiFindings = state.poiFindings,
          proposedPlan = Some(plan),
          accommodations = state.accommodations,
          finalPlan = state.finalPlan,
          errors = state.errors
        )

      case Event.AccommodationsFound(stays) =>
        state.copy(
          workflowId = state.workflowId,
          startTime = state.startTime,
          travelBrief = state.travelBrief,
          itineraryIdeas = state.itineraryIdeas,
          poiFindings = state.poiFindings,
          proposedPlan = state.proposedPlan,
          accommodations = stays,
          finalPlan = state.finalPlan,
          errors = state.errors
        )

      case Event.PlanFinalized(finalPlan) =>
        state.copy(
          workflowId = state.workflowId,
          startTime = state.startTime,
          travelBrief = state.travelBrief,
          itineraryIdeas = state.itineraryIdeas,
          poiFindings = state.poiFindings,
          proposedPlan = state.proposedPlan,
          accommodations = state.accommodations,
          finalPlan = Some(finalPlan),
          errors = state.errors,
          completed = true
        )

      case Event.ErrorOccurred(error) =>
        state.copy(
          workflowId = state.workflowId,
          startTime = state.startTime,
          travelBrief = state.travelBrief,
          itineraryIdeas = state.itineraryIdeas,
          poiFindings = state.poiFindings,
          proposedPlan = state.proposedPlan,
          accommodations = state.accommodations,
          finalPlan = state.finalPlan,
          errors = error :: state.errors
        )

      case Event.WorkflowReset(reason) =>
        initialState(state.workflowId).copy(
          workflowId = state.workflowId,
          startTime = state.startTime, // Keep original start time
          travelBrief = None,
          itineraryIdeas = None,
          poiFindings = None,
          proposedPlan = None,
          accommodations = List.empty,
          finalPlan = None,
          errors = List(s"Workflow reset: $reason"),
          completed = false
        )
    }
  }

  /**
   * Check if a state represents a completed workflow.
   */
  def isCompleted(state: State): Boolean = {
    state.completed && state.finalPlan.isDefined
  }

  /**
   * Check if a state represents a failed workflow.
   */
  def hasErrors(state: State): Boolean = {
    state.errors.nonEmpty
  }

  /**
   * Get the current progress of the workflow as a percentage.
   */
  def getProgress(state: State): Double = {
    val steps = List(
      state.travelBrief.isDefined,
      state.itineraryIdeas.isDefined,
      state.poiFindings.isDefined,
      state.proposedPlan.isDefined,
      state.accommodations.nonEmpty,
      state.finalPlan.isDefined
    )
    
    val completedSteps = steps.count(identity)
    (completedSteps.toDouble / steps.length) * 100
  }
}
