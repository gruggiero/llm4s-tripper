package io.github.llm4s.tripper.workflow.runtime

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers
import workflows4s.runtime.*
import workflows4s.runtime.instanceengine.WorkflowInstanceEngine
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext

class WorkflowRuntimeFactoryTest extends AnyFreeSpec with Matchers {

  "WorkflowRuntimeFactory" - {

    "createDefaultEngine" - {
      "should create a basic workflow engine" in {
        val engine = WorkflowRuntimeFactory.createDefaultEngine()
        
        engine shouldBe a[WorkflowInstanceEngine]
      }
    }

    "createDefaultInMemoryRuntime" - {
      "should create async runtime with proper configuration" in {
        // Create a simple workflow that compiles correctly
        val workflow = TravelPlanningWorkflowContext.WIO.pure(
          TravelPlanningWorkflowContext.initialState("test-workflow")
        ).named("test-workflow")
        
        val initialState = TravelPlanningWorkflowContext.initialState("test-workflow")

        // Test that the factory method compiles and creates the right type
        val runtimeResult = WorkflowRuntimeFactory.createDefaultInMemoryRuntime(
          workflow, 
          initialState,
          Some("test-template-id")
        )

        // Verify it returns the correct IO wrapper type
        runtimeResult shouldBe a[IO[InMemoryRuntime[TravelPlanningWorkflowContext.Ctx]]]
        
        // Execute the IO to verify runtime creation works
        val runtime = runtimeResult.unsafeRunSync()
        
        // Verify runtime properties
        runtime shouldBe a[InMemoryRuntime[TravelPlanningWorkflowContext.Ctx]]
        runtime.templateId shouldBe "test-template-id"
        runtime.workflow shouldBe workflow
      }

      "should generate unique template IDs when not provided" in {
        val workflow = TravelPlanningWorkflowContext.WIO.pure(
          TravelPlanningWorkflowContext.initialState("id-test")
        ).named("id-test")
        
        val initialState = TravelPlanningWorkflowContext.initialState("id-test")

        val runtime1 = WorkflowRuntimeFactory.createDefaultInMemoryRuntime(
          workflow, 
          initialState
        ).unsafeRunSync()

        val runtime2 = WorkflowRuntimeFactory.createDefaultInMemoryRuntime(
          workflow, 
          initialState
        ).unsafeRunSync()

        runtime1.templateId should startWith("travel-planning-async-")
        runtime2.templateId should startWith("travel-planning-async-")
        runtime1.templateId should not be runtime2.templateId
        runtime1.templateId should have length 30 // travel-planning-async- + 8 chars
        runtime2.templateId should have length 30
      }
    }

    "createDefaultInMemorySyncRuntime" - {
      "should create sync runtime with proper configuration" in {
        val workflow = TravelPlanningWorkflowContext.WIO.pure(
          TravelPlanningWorkflowContext.initialState("sync-test")
        ).named("sync-test")
        
        val initialState = TravelPlanningWorkflowContext.initialState("sync-test")

        // Test sync runtime creation
        val runtime = WorkflowRuntimeFactory.createDefaultInMemorySyncRuntime(
          workflow, 
          initialState,
          Some("sync-test-template")
        )

        // Verify runtime properties
        runtime shouldBe a[InMemorySyncRuntime[TravelPlanningWorkflowContext.Ctx]]
        runtime.templateId shouldBe "sync-test-template"
        runtime.workflow shouldBe workflow
      }

      "should generate unique sync template IDs" in {
        val workflow = TravelPlanningWorkflowContext.WIO.pure(
          TravelPlanningWorkflowContext.initialState("sync-id-test")
        ).named("sync-id-test")
        
        val initialState = TravelPlanningWorkflowContext.initialState("sync-id-test")

        val runtime1 = WorkflowRuntimeFactory.createDefaultInMemorySyncRuntime(
          workflow, 
          initialState
        )

        val runtime2 = WorkflowRuntimeFactory.createDefaultInMemorySyncRuntime(
          workflow, 
          initialState
        )

        runtime1.templateId should startWith("travel-planning-sync-")
        runtime2.templateId should startWith("travel-planning-sync-")
        runtime1.templateId should not be runtime2.templateId
      }
    }

    "Runtime functionality" - {
      "should support instance creation and basic operations" in {
        val workflow = TravelPlanningWorkflowContext.WIO.pure(
          TravelPlanningWorkflowContext.initialState("functional-test")
        ).named("functional-test")
        
        val initialState = TravelPlanningWorkflowContext.initialState("functional-test")

        // Create async runtime
        val asyncRuntime = WorkflowRuntimeFactory.createDefaultInMemoryRuntime(
          workflow, 
          initialState
        ).unsafeRunSync()

        // Test instance creation
        val instance = asyncRuntime.createInstance("test-instance-1").unsafeRunSync()
        
        // Verify instance properties
        instance.id.instanceId shouldBe "test-instance-1"
        instance.id.templateId shouldBe asyncRuntime.templateId
        
        // Test state querying
        val currentState = instance.queryState().unsafeRunSync()
        currentState.workflowId shouldBe "functional-test"
        currentState.travelBrief shouldBe None
        currentState.completed shouldBe false
        
        // Test progress tracking
        val progress = instance.getProgress.unsafeRunSync()
        progress should not be null
        
        // Test expected signals
        val expectedSignals = instance.getExpectedSignals.unsafeRunSync()
        expectedSignals shouldBe a[List[?]]
      }

      "should support sync runtime operations" in {
        val workflow = TravelPlanningWorkflowContext.WIO.pure(
          TravelPlanningWorkflowContext.initialState("sync-functional-test")
        ).named("sync-functional-test")
        
        val initialState = TravelPlanningWorkflowContext.initialState("sync-functional-test")

        // Create sync runtime
        val syncRuntime = WorkflowRuntimeFactory.createDefaultInMemorySyncRuntime(
          workflow, 
          initialState
        )

        // Test instance creation
        val instance = syncRuntime.createInstance("sync-test-instance-1")
        
        // Verify instance properties
        instance.id.instanceId shouldBe "sync-test-instance-1"
        instance.id.templateId shouldBe syncRuntime.templateId
        
        // Test state querying (sync version)
        val currentState = instance.queryState()
        currentState.workflowId shouldBe "sync-functional-test"
        currentState.travelBrief shouldBe None
        currentState.completed shouldBe false
        
        // Test progress tracking (sync version)
        val progress = instance.getProgress
        progress should not be null
        
        // Test expected signals (sync version)
        val expectedSignals = instance.getExpectedSignals
        expectedSignals shouldBe a[List[?]]
      }
    }

    "Factory method validation" - {
      "should handle both async and sync runtime creation consistently" in {
        val workflow = TravelPlanningWorkflowContext.WIO.pure(
          TravelPlanningWorkflowContext.initialState("consistency-test")
        ).named("consistency-test")
        
        val initialState = TravelPlanningWorkflowContext.initialState("consistency-test")

        // Create both runtime types
        val asyncRuntime = WorkflowRuntimeFactory.createDefaultInMemoryRuntime(
          workflow, 
          initialState,
          Some("consistency-async")
        ).unsafeRunSync()

        val syncRuntime = WorkflowRuntimeFactory.createDefaultInMemorySyncRuntime(
          workflow, 
          initialState,
          Some("consistency-sync")
        )

        // Verify both have the same workflow
        asyncRuntime.workflow shouldBe syncRuntime.workflow
        asyncRuntime.workflow shouldBe workflow
        
        // Verify template IDs are set correctly
        asyncRuntime.templateId shouldBe "consistency-async"
        syncRuntime.templateId shouldBe "consistency-sync"
        
        // Verify both are correct types
        asyncRuntime shouldBe a[InMemoryRuntime[TravelPlanningWorkflowContext.Ctx]]
        syncRuntime shouldBe a[InMemorySyncRuntime[TravelPlanningWorkflowContext.Ctx]]
      }
    }
  }
}
