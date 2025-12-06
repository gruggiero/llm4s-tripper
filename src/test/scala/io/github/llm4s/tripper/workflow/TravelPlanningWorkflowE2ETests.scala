package io.github.llm4s.tripper.workflow

import cats.effect.unsafe.implicits.global
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import io.github.llm4s.tripper.workflow.steps.StepProvider
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers

import java.time.LocalDate

/**
 * End-to-end tests for the travel planning workflow.
 * Tests workflow composition and state management.
 * 
 * Note: Full E2E execution tests require MCP server setup.
 * These tests focus on workflow composition and type safety.
 */
class TravelPlanningWorkflowE2ETests extends AnyFreeSpec with Matchers {

  "TravelPlanningWorkflow E2E Tests" - {

    "Complete workflow composition" - {

      "should create valid composed workflow with StepProvider" in {
        val llmClients: ConfiguredClients = ConfiguredClients.default.unsafeRunSync()
        val stepProvider: StepProvider = StepProvider.mock(llmClients)
        val workflow = TravelPlanningWorkflow.createWorkflow(stepProvider)
        
        workflow should not be null
      }

      "should create initial state with travel brief and travelers" in {
        val travelBrief: TravelBrief = createTestTravelBrief()
        val travelers: List[Traveler] = List(createTestTraveler())
        val initialState: TravelPlanningState = WorkflowFactory.createInitialState(travelBrief, travelers)
        
        initialState.travelBrief shouldBe Some(travelBrief)
        initialState.travelers shouldBe travelers
        initialState.workflowId should not be empty
        initialState.completed shouldBe false
      }

      "should compose all steps using >>> operator" in {
        val llmClients: ConfiguredClients = ConfiguredClients.default.unsafeRunSync()
        val stepProvider: StepProvider = StepProvider.mock(llmClients)
        val workflow = TravelPlanningWorkflow.createWorkflow(stepProvider)
        
        // The workflow should be a composition of all steps
        workflow should not be null
      }
    }

    "WorkflowFactory" - {

      "should create mock workflow" in {
        val llmClients: ConfiguredClients = ConfiguredClients.default.unsafeRunSync()
        val workflow = WorkflowFactory.createMockWorkflow(llmClients)
        
        workflow should not be null
      }

      "should create initial state" in {
        val travelBrief: TravelBrief = createTestTravelBrief()
        val travelers: List[Traveler] = List(createTestTraveler())
        val state: TravelPlanningState = WorkflowFactory.createInitialState(travelBrief, travelers)
        
        state.travelBrief shouldBe Some(travelBrief)
        state.travelers shouldBe travelers
        state.workflowId should not be empty
      }
    }

    "State management" - {

      "should create empty state" in {
        val emptyState: TravelPlanningState = TravelPlanningState.empty
        
        emptyState.workflowId shouldBe ""
        emptyState.travelBrief shouldBe None
        emptyState.travelers shouldBe empty
        emptyState.completed shouldBe false
      }

      "should create initial state without travel brief" in {
        val state: TravelPlanningState = createInitialStateWithoutTravelBrief()
        
        state.travelBrief shouldBe None
        state.travelers should not be empty
      }
    }

    "Error types" - {

      "should support POIDiscoveryError in union" in {
        val error: TravelPlanningWorkflow.StepErrorUnion = steps.POIDiscoveryError.MissingInput("Test")
        error shouldBe a[steps.POIDiscoveryError]
      }

      "should support POIResearchError in union" in {
        val error: TravelPlanningWorkflow.StepErrorUnion = steps.POIResearchError.LLMFailure("Test")
        error shouldBe a[steps.POIResearchError]
      }

      "should support TravelPlanGenerationError in union" in {
        val error: TravelPlanningWorkflow.StepErrorUnion = steps.TravelPlanGenerationError.InvalidOutput("Test")
        error shouldBe a[steps.TravelPlanGenerationError]
      }

      "should support AccommodationDiscoveryError in union" in {
        val error: TravelPlanningWorkflow.StepErrorUnion = steps.AccommodationDiscoveryError.SearchFailure("Test")
        error shouldBe a[steps.AccommodationDiscoveryError]
      }

      "should support PlanFinalizationError in union" in {
        val error: TravelPlanningWorkflow.StepErrorUnion = steps.PlanFinalizationError.FormattingError("Test")
        error shouldBe a[steps.PlanFinalizationError]
      }
    }
  }

  // Helper methods for test data creation
  
  private def createTestTravelBrief(): TravelBrief = {
    JourneyTravelBrief(
      from = "New York",
      to = "Paris",
      startDate = LocalDate.now().plusDays(7),
      endDate = LocalDate.now().plusDays(9),
      transportPreference = Some(TransportMode.Flight),
      additionalNotes = Some("First time in Paris")
    )
  }

  private def createTestTraveler(): Traveler = {
    Traveler(
      name = "John Doe",
      interests = List("travel", "culture"),
      dietaryRestrictions = List.empty,
      mobilityConsiderations = None
    )
  }

  private def createInitialStateWithoutTravelBrief(): TravelPlanningState = {
    initialState("test-workflow-no-brief").copy(
      travelBrief = None,
      travelers = List(createTestTraveler())
    )
  }
}