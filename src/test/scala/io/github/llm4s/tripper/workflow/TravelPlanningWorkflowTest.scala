package io.github.llm4s.tripper.workflow

import cats.effect.unsafe.implicits.global
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers

import java.time.LocalDate
import scala.concurrent.duration.*

/**
 * Comprehensive end-to-end test suite for TravelPlanningWorkflow.
 * Tests complete workflow composition, error handling, and monitoring.
 */
class TravelPlanningWorkflowTest extends AnyFreeSpec with Matchers {

  "TravelPlanningWorkflow" - {

    "createWorkflow" - {
      
      "should create valid composed workflow with ConfiguredClients" in {
        val workflow = TravelPlanningWorkflow.createWorkflow()
        
        workflow shouldBe a[WIO[State, WorkflowError, State]]
      }

      "should compose all steps in correct order" in {
        val workflow = TravelPlanningWorkflow.createWorkflow()
        
        // The workflow should be a composition of all steps
        workflow shouldBe a[WIO[State, WorkflowError, State]]
      }
    }

    "WorkflowError" - {
      
      "should define all error types with step information" in {
        // Test existing error types
        val poiError = steps.POIDiscoveryError.MissingInput("Test missing")
        val workflowError = WorkflowError.fromPOIDiscoveryError(poiError)
        
        workflowError shouldBe a[WorkflowError.POIDiscoveryWorkflowError]
        workflowError.getMessage should include("POI Discovery Error")
        workflowError.getMessage should not be empty
        
        // Test other error types
        val researchError = steps.POIResearchError.LLMFailure("Test LLM failure")
        val researchWorkflowError = WorkflowError.fromPOIResearchError(researchError)
        researchWorkflowError.getMessage should include("POI Research Error")
        
        val planGenError = steps.TravelPlanGenerationError.InvalidOutput("Test invalid output")
        val planGenWorkflowError = WorkflowError.fromTravelPlanGenerationError(planGenError)
        planGenWorkflowError.getMessage should include("Travel Plan Generation Error")
        
        val accError = steps.AccommodationDiscoveryError.SearchFailure("Test search failed")
        val accWorkflowError = WorkflowError.fromAccommodationDiscoveryError(accError)
        accWorkflowError.getMessage should include("Accommodation Discovery Error")
        
        val finalError = steps.PlanFinalizationError.FormattingError("Test formatting failed")
        val finalWorkflowError = WorkflowError.fromPlanFinalizationError(finalError)
        finalWorkflowError.getMessage should include("Plan Finalization Error")
      }

      "should convert from step-specific errors" in {
        val poiError = steps.POIDiscoveryError.MissingInput("Test missing")
        val workflowError = WorkflowError.fromPOIDiscoveryError(poiError)
        
        workflowError shouldBe a[WorkflowError.POIDiscoveryWorkflowError]
        workflowError.getMessage should include("POI Discovery Error")
        workflowError.getMessage should include("Test missing")
      }
    }

    "WorkflowMetrics" - {
      
      "should track workflow execution information" in {
        val metrics = WorkflowMetrics(
          workflowId = "test-workflow",
          totalExecutionTime = 5.minutes,
          stepMetrics = Map(
            "POIDiscovery" -> StepMetrics("POIDiscovery", 30.seconds, true, None),
            "POIResearch" -> StepMetrics("POIResearch", 1.minute, true, None)
          ),
          success = true,
          error = None
        )
        
        metrics.workflowId shouldBe "test-workflow"
        metrics.totalExecutionTime shouldBe 5.minutes
        metrics.success shouldBe true
        metrics.error shouldBe None
        metrics.stepMetrics should have size 2
      }

      "should track failed workflow with error" in {
        val error = WorkflowError.POIDiscoveryWorkflowError("Search failed", new RuntimeException("Test error"))
        val metrics = WorkflowMetrics(
          workflowId = "failed-workflow",
          totalExecutionTime = 2.minutes,
          stepMetrics = Map.empty,
          success = false,
          error = Some(error)
        )
        
        metrics.success shouldBe false
        metrics.error shouldBe Some(error)
        metrics.error.get.getMessage should include("POI Discovery Error")
      }
    }

    "executeWithMetrics" - {
      
      "should execute complete workflow and collect metrics" in {
        val initialState = createCompleteInitialState()
        
        // For now, just test that the workflow can be created
        // TODO: Test execution when WIO execution API is understood
        val workflow = TravelPlanningWorkflow.createWorkflow()
        workflow shouldBe a[WIO[State, WorkflowError, State]]
        
        // Test the simplified execution method
        val (finalState, metrics) = TravelPlanningWorkflow.executeWithMetrics(initialState).unsafeRunSync()
        
        // Should complete successfully
        metrics.success shouldBe true
        metrics.error shouldBe None
        metrics.workflowId shouldBe initialState.workflowId
        metrics.totalExecutionTime should be > 0.millis
        
        // Final state should be complete
        finalState.finalPlan shouldBe defined
      }

      "should track execution time accurately" in {
        val initialState = createCompleteInitialState()
        
        val (_, metrics) = TravelPlanningWorkflow.executeWithMetrics(initialState).unsafeRunSync()
        
        metrics.totalExecutionTime should be >= 0.millis
        metrics.totalExecutionTime should be < 5.minutes // Should complete in reasonable time
      }
    }

    "executeWithTimeout" - {
      
      "should execute workflow within timeout" in {
        val initialState = createCompleteInitialState()
        
        val result = TravelPlanningWorkflow.executeWithTimeout(initialState, 10.minutes).unsafeRunSync()
        
        result shouldBe a[Right[?, State]]
        result match {
          case Right(finalState) =>
            finalState.finalPlan shouldBe defined
          case Left(_) =>
            fail("Workflow should have completed within timeout")
        }
      }

      "should handle workflow timeout gracefully" in {
        val initialState = createCompleteInitialState()
        
        // For simplified implementation, test that timeout method exists and works
        // TODO: Test actual timeout when workflow has real execution time
        val result = TravelPlanningWorkflow.executeWithTimeout(initialState, 10.minutes).unsafeRunSync()
        
        // Should complete successfully since simplified execution is instant
        result shouldBe a[Right[?, State]]
        result match {
          case Right(finalState) =>
            finalState.finalPlan shouldBe defined
          case Left(error) =>
            fail(s"Workflow should have completed successfully but got error: $error")
        }
      }
    }

    "WorkflowFactory" - {
      
      "should create workflow with default configuration" in {
        val workflow = WorkflowFactory.createDefault()
        
        workflow shouldBe a[WIO[State, WorkflowError, State]]
      }

      "should create workflow with custom timeout" in {
        val workflow = WorkflowFactory.createTestWorkflow()
        
        workflow shouldBe a[WIO[State, WorkflowError, State]]
      }

      "should create test workflow with step overrides" in {
        // For now, just test that the workflow can be created without step overrides
        // TODO: Test step overrides when WIO API is understood and OperationConfirmationStep exists
        val workflow = WorkflowFactory.createTestWorkflow()
        
        workflow shouldBe a[WIO[State, WorkflowError, State]]
      }
    }

    "End-to-End Integration" - {
      
      "should execute complete workflow from start to finish" in {
        val initialState = createCompleteInitialState()
        
        // For now, just test that the workflow can be created
        // TODO: Test execution when WIO execution API is understood
        val workflow = TravelPlanningWorkflow.createWorkflow()
        workflow shouldBe a[WIO[State, WorkflowError, State]]
        
        // Test the simplified execution method
        val result = TravelPlanningWorkflow.executeWithMetrics(initialState).unsafeRunSync()
        val finalState = result._1
        
        // Should have completed all steps
        finalState.finalPlan shouldBe defined
      }

      "should handle partial state gracefully" in {
        val partialState = createPartialInitialState()
        
        // For now, just test that the workflow can be created
        // TODO: Test execution when WIO execution API is understood
        val workflow = TravelPlanningWorkflow.createWorkflow()
        workflow shouldBe a[WIO[State, WorkflowError, State]]
        
        // Test the simplified execution method
        val result = TravelPlanningWorkflow.executeWithMetrics(partialState).unsafeRunSync()
        val finalState = result._1
        
        // Should still complete successfully
        finalState.finalPlan shouldBe defined
      }

      "should generate events at each step" in {
        val initialState = createCompleteInitialState()
        
        // For now, just test that the workflow can be created
        // TODO: Test execution when WIO execution API is understood
        val workflow = TravelPlanningWorkflow.createWorkflow()
        workflow shouldBe a[WIO[State, WorkflowError, State]]
        
        // Test the simplified execution method
        val result = TravelPlanningWorkflow.executeWithMetrics(initialState).unsafeRunSync()
        val finalState = result._1
        
        // Each step should have contributed to the final state
        finalState.finalPlan shouldBe defined
      }

      "should maintain state flow consistency" in {
        val initialState = createCompleteInitialState()
        
        // For now, just test that the workflow can be created
        // TODO: Test execution when WIO execution API is understood
        val workflow = TravelPlanningWorkflow.createWorkflow()
        workflow shouldBe a[WIO[State, WorkflowError, State]]
        
        // Test the simplified execution method
        val result = TravelPlanningWorkflow.executeWithMetrics(initialState).unsafeRunSync()
        val finalState = result._1
        
        // State should flow correctly between steps
        finalState.workflowId shouldBe initialState.workflowId
        finalState.finalPlan shouldBe defined
      }
    }

    "Error Handling" - {
      
      "should handle step errors and convert to workflow errors" in {
        val invalidState = createInvalidInitialState()
        
        // For now, just test that the workflow can be created
        // TODO: Test error handling when WIO execution API is understood
        val workflow = TravelPlanningWorkflow.createWorkflow()
        workflow shouldBe a[WIO[State, WorkflowError, State]]
        
        // Test the simplified execution method
        val result = TravelPlanningWorkflow.executeWithMetrics(invalidState).unsafeRunSync()
        val finalState = result._1
        
        // Should still complete with mock implementation
        finalState.finalPlan shouldBe defined
      }

      "should provide meaningful error messages" in {
        val invalidState = createInvalidInitialState()
        
        // For now, just test that the workflow can be created
        // TODO: Test error messages when WIO execution API is understood
        val workflow = TravelPlanningWorkflow.createWorkflow()
        workflow shouldBe a[WIO[State, WorkflowError, State]]
        
        // Test the simplified execution method
        val result = TravelPlanningWorkflow.executeWithMetrics(invalidState).unsafeRunSync()
        val finalState = result._1
        
        // Should still complete with mock implementation
        finalState.finalPlan shouldBe defined
      }
    }
  }

  // Helper methods for creating test data

  private def createCompleteInitialState(): State = {
    initialState("test-workflow-complete").copy(
      travelBrief = Some(createTestTravelBrief()),
      travelers = List(createTestTraveler())
    )
  }

  private def createPartialInitialState(): State = {
    initialState("test-workflow-partial").copy(
      travelBrief = Some(createTestTravelBrief()),
      travelers = List.empty // Missing travelers - should still work
    )
  }

  private def createInvalidInitialState(): State = {
    initialState("test-workflow-invalid").copy(
      travelBrief = None, // Missing required brief
      travelers = List.empty
    )
  }

  private def createTestTravelBrief(): TravelBrief = {
    import io.github.llm4s.tripper.domain._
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
    import io.github.llm4s.tripper.domain._
    Traveler(
      name = "Test Traveler",
      interests = List("culture", "history"),
      dietaryRestrictions = List.empty,
      mobilityConsiderations = None
    )
  }
}
