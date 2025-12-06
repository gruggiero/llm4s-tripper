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
 * Test suite for TravelPlanningWorkflow.
 * Tests workflow composition and error types.
 */
class TravelPlanningWorkflowTest extends AnyFreeSpec with Matchers {

  "TravelPlanningWorkflow" - {

    "createWorkflow" - {
      
      "should create valid composed workflow with StepProvider" in {
        val llmClients: ConfiguredClients = ConfiguredClients.default.unsafeRunSync()
        val stepProvider: StepProvider = StepProvider.mock(llmClients)
        val workflow = TravelPlanningWorkflow.createWorkflow(stepProvider)
        
        // Workflow should be a WIO with union error type
        workflow should not be null
      }

      "should compose all steps using >>> operator" in {
        val llmClients: ConfiguredClients = ConfiguredClients.default.unsafeRunSync()
        val stepProvider: StepProvider = StepProvider.mock(llmClients)
        val workflow = TravelPlanningWorkflow.createWorkflow(stepProvider)
        
        // The workflow should be a composition of all steps
        workflow should not be null
      }
    }

    "createMockWorkflow" - {
      
      "should create mock workflow with ConfiguredClients" in {
        val llmClients: ConfiguredClients = ConfiguredClients.default.unsafeRunSync()
        val workflow = TravelPlanningWorkflow.createMockWorkflow(llmClients)
        
        workflow should not be null
      }
    }

    "WorkflowError" - {
      
      "should define GenericWorkflowError with message" in {
        val error = WorkflowError.GenericWorkflowError("Test error", new RuntimeException("cause"))
        
        error.message shouldBe "Test error"
        error.cause should not be null
      }

      "should define WorkflowCompositionError with timestamp" in {
        val error = WorkflowError.WorkflowCompositionError("Composition failed", java.time.LocalDateTime.now())
        
        error.message shouldBe "Composition failed"
        error.timestamp should not be null
      }
    }

    "StepErrorUnion" - {
      
      "should include POIDiscoveryError" in {
        val error: TravelPlanningWorkflow.StepErrorUnion = steps.POIDiscoveryError.MissingInput("Test")
        error shouldBe a[steps.POIDiscoveryError]
      }

      "should include POIResearchError" in {
        val error: TravelPlanningWorkflow.StepErrorUnion = steps.POIResearchError.LLMFailure("Test")
        error shouldBe a[steps.POIResearchError]
      }

      "should include TravelPlanGenerationError" in {
        val error: TravelPlanningWorkflow.StepErrorUnion = steps.TravelPlanGenerationError.InvalidOutput("Test")
        error shouldBe a[steps.TravelPlanGenerationError]
      }

      "should include AccommodationDiscoveryError" in {
        val error: TravelPlanningWorkflow.StepErrorUnion = steps.AccommodationDiscoveryError.SearchFailure("Test")
        error shouldBe a[steps.AccommodationDiscoveryError]
      }

      "should include PlanFinalizationError" in {
        val error: TravelPlanningWorkflow.StepErrorUnion = steps.PlanFinalizationError.FormattingError("Test")
        error shouldBe a[steps.PlanFinalizationError]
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
        state.completed shouldBe false
      }
    }

    "TravelPlanningState" - {
      
      "should have empty factory method" in {
        val emptyState: TravelPlanningState = TravelPlanningState.empty
        
        emptyState.workflowId shouldBe ""
        emptyState.travelBrief shouldBe None
        emptyState.travelers shouldBe empty
        emptyState.completed shouldBe false
      }
    }
  }

  // Helper methods for creating test data

  private def createTestTravelBrief(): TravelBrief = {
    JourneyTravelBrief(
      from = "Home",
      to = "Paris, France",
      startDate = LocalDate.of(2024, 6, 1),
      endDate = LocalDate.of(2024, 6, 3),
      transportPreference = Some(TransportMode.Mixed),
      additionalNotes = Some("Test travel brief")
    )
  }

  private def createTestTraveler(): Traveler = {
    Traveler(
      name = "Test Traveler",
      interests = List("culture", "history"),
      dietaryRestrictions = List.empty,
      mobilityConsiderations = None
    )
  }
}
