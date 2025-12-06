package io.github.llm4s.tripper.workflow

import cats.effect.IO
import io.github.llm4s.tripper.domain.{TravelBrief, Traveler}
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.mcp.MCPClientManagerLike
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.{State, TravelPlanningState, WIO}

import java.time.LocalDateTime

/**
 * Factory for creating TravelPlanningWorkflow instances.
 * 
 * ⚠️ IMPORTANT: All workflow creation MUST go through TravelPlanningWorkflow.
 * This factory provides convenience methods only.
 */
object WorkflowFactory {
  
  /**
   * Create the REAL workflow (DEFAULT).
   * Uses real MCP tools and LLM.
   */
  def createRealWorkflow(
    mcpClientManager: MCPClientManagerLike,
    llmClients: ConfiguredClients
  ): IO[WIO[State, Nothing, State]] = {
    TravelPlanningWorkflow.createRealWorkflow(mcpClientManager, llmClients)
  }
  
  /**
   * Create the MOCK workflow.
   * Used when --useMockData flag is provided.
   */
  def createMockWorkflow(llmClients: ConfiguredClients): WIO[State, Nothing, State] = {
    TravelPlanningWorkflow.createMockWorkflow(llmClients)
  }
  
  /**
   * Create an initial state for the workflow.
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
}
