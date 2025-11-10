package io.github.llm4s.tripper.workflow

import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*

import java.time.LocalDateTime

/**
 * Factory for creating TravelPlanningWorkflow instances with different configurations.
 * 
 * Provides convenient methods for creating workflows with default or custom configurations.
 * This is part of Task 3.7 success criteria: WorkflowFactory.scala implementation.
 * 
 * Note: TravelPlanningWorkflow is implemented as an object with static methods,
 * so this factory provides convenience methods for state creation and workflow creation.
 */
object WorkflowFactory {
  
  /**
   * Create a TravelPlanningWorkflow with default configuration.
   * 
   * @return WIO containing the workflow definition
   */
  def createDefault(): WIO[State, WorkflowError, State] = {
    TravelPlanningWorkflow.createWorkflow()
  }
  
  /**
   * Create a TravelPlanningWorkflow for testing purposes.
   * 
   * @return WIO containing the test workflow definition
   */
  def createTestWorkflow(): WIO[State, WorkflowError, State] = {
    TravelPlanningWorkflow.createWorkflow()
  }
  
  /**
   * Create an initial state for the workflow.
   * 
   * @param travelBrief Initial travel brief
   * @param travelers List of travelers
   * @return Initial workflow state
   */
  def createInitialState(
    travelBrief: TravelBrief,
    travelers: List[Traveler]
  ): TravelPlanningState = {
    TravelPlanningState(
      workflowId = s"workflow-${java.util.UUID.randomUUID().toString}",
      startTime = LocalDateTime.now(),
      travelBrief = Some(travelBrief),
      travelers = travelers,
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
   * Create a complete workflow with initial state and workflow definition.
   * 
   * @param travelBrief Initial travel brief
   * @param travelers List of travelers
   * @return tuple of (initialState, workflowDefinition)
   */
  def createCompleteWorkflow(
    travelBrief: TravelBrief,
    travelers: List[Traveler]
  ): (TravelPlanningState, WIO[State, WorkflowError, State]) = {
    val workflow = createDefault()
    val initialState = createInitialState(travelBrief, travelers)
    
    (initialState, workflow)
  }
}
