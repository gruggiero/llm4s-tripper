package io.github.llm4s.tripper.workflow.runtime

import cats.effect.IO
import io.github.llm4s.tripper.logging.TripperLogger
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext
import workflows4s.runtime.*
import workflows4s.runtime.instanceengine.WorkflowInstanceEngine
import workflows4s.runtime.registry.WorkflowRegistry
import workflows4s.runtime.wakeup.KnockerUpper
import workflows4s.wio.WIO
import java.time.Clock
import java.util.UUID

/**
 * Factory for creating workflow runtimes for the travel planning system.
 * Provides both async and sync runtime options with proper configuration.
 */
object WorkflowRuntimeFactory {

  /**
   * Create an async InMemoryRuntime for travel planning workflows.
   * 
   * @param workflow The workflow definition
   * @param initialState The initial state for the workflow
   * @param engine The workflow instance engine
   * @param templateId Optional template ID (generated if not provided)
   * @return IO wrapping the configured runtime
   */
  def createInMemoryRuntime(
    workflow: WIO.Initial[TravelPlanningWorkflowContext.Ctx],
    initialState: TravelPlanningWorkflowContext.State,
    engine: WorkflowInstanceEngine,
    templateId: Option[String] = None
  ): IO[InMemoryRuntime[TravelPlanningWorkflowContext.Ctx]] = {
    val id = templateId.getOrElse(s"travel-planning-async-${UUID.randomUUID().toString.take(8)}")
    
    for {
      logger <- TripperLogger.forWorkflow[IO]
      _ <- logger.info(s"Creating async InMemoryRuntime with template ID: $id")
      runtime <- InMemoryRuntime.default(workflow, initialState, engine, id)
      _ <- logger.info(s"Successfully created async InMemoryRuntime: $id")
    } yield runtime
  }

  /**
   * Create a sync InMemorySyncRuntime for travel planning workflows.
   * 
   * @param workflow The workflow definition
   * @param initialState The initial state for the workflow
   * @param engine The workflow instance engine
   * @param templateId Optional template ID (generated if not provided)
   * @return The configured sync runtime
   */
  def createInMemorySyncRuntime(
    workflow: WIO.Initial[TravelPlanningWorkflowContext.Ctx],
    initialState: TravelPlanningWorkflowContext.State,
    engine: WorkflowInstanceEngine,
    templateId: Option[String] = None
  ): InMemorySyncRuntime[TravelPlanningWorkflowContext.Ctx] = {
    val id = templateId.getOrElse(s"travel-planning-sync-${UUID.randomUUID().toString.take(8)}")
    
    // For sync runtime, we'll log directly since we don't have IO context
    println(s"Creating sync InMemorySyncRuntime with template ID: $id")
    val runtime = InMemorySyncRuntime.create(workflow, initialState, engine, id)
    println(s"Successfully created sync InMemorySyncRuntime: $id")
    
    runtime
  }

  /**
   * Create an async runtime with default engine configuration.
   * 
   * @param workflow The workflow definition
   * @param initialState The initial state for the workflow
   * @param templateId Optional template ID
   * @return IO wrapping the configured runtime with default engine
   */
  def createDefaultInMemoryRuntime(
    workflow: WIO.Initial[TravelPlanningWorkflowContext.Ctx],
    initialState: TravelPlanningWorkflowContext.State,
    templateId: Option[String] = None
  ): IO[InMemoryRuntime[TravelPlanningWorkflowContext.Ctx]] = {
    val engine = createDefaultEngine()
    createInMemoryRuntime(workflow, initialState, engine, templateId)
  }

  /**
   * Create a sync runtime with default engine configuration.
   * 
   * @param workflow The workflow definition
   * @param initialState The initial state for the workflow
   * @param templateId Optional template ID
   * @return The configured sync runtime with default engine
   */
  def createDefaultInMemorySyncRuntime(
    workflow: WIO.Initial[TravelPlanningWorkflowContext.Ctx],
    initialState: TravelPlanningWorkflowContext.State,
    templateId: Option[String] = None
  ): InMemorySyncRuntime[TravelPlanningWorkflowContext.Ctx] = {
    val engine = createDefaultEngine()
    createInMemorySyncRuntime(workflow, initialState, engine, templateId)
  }

  /**
   * Create a default workflow instance engine.
   * Uses basic configuration suitable for travel planning workflows.
   */
  def createDefaultEngine(
    clock: Clock = Clock.systemUTC()
  ): WorkflowInstanceEngine = {
    WorkflowInstanceEngine.basic(clock)
  }

  /**
   * Create a full-featured workflow instance engine with wakeups and registry.
   * 
   * @param knockerUpper Agent for handling wakeups
   * @param registry Agent for workflow registration
   * @param clock Time source for the engine
   * @return Configured workflow instance engine
   */
  def createFullEngine(
    knockerUpper: KnockerUpper.Agent,
    registry: WorkflowRegistry.Agent,
    clock: Clock = Clock.systemUTC()
  ): WorkflowInstanceEngine = {
    WorkflowInstanceEngine.default(knockerUpper, registry, clock)
  }

  /**
   * Create a runtime for testing purposes with minimal configuration.
   */
  def createTestRuntime(
    workflow: WIO.Initial[TravelPlanningWorkflowContext.Ctx],
    initialState: TravelPlanningWorkflowContext.State
  ): IO[InMemoryRuntime[TravelPlanningWorkflowContext.Ctx]] = {
    val testEngine = createDefaultEngine()
    val testTemplateId = s"test-runtime-${UUID.randomUUID().toString.take(8)}"
    
    createInMemoryRuntime(workflow, initialState, testEngine, Some(testTemplateId))
  }

  /**
   * Create a sync runtime for testing purposes.
   */
  def createTestSyncRuntime(
    workflow: WIO.Initial[TravelPlanningWorkflowContext.Ctx],
    initialState: TravelPlanningWorkflowContext.State
  ): InMemorySyncRuntime[TravelPlanningWorkflowContext.Ctx] = {
    val testEngine = createDefaultEngine()
    val testTemplateId = s"test-sync-runtime-${UUID.randomUUID().toString.take(8)}"
    
    createInMemorySyncRuntime(workflow, initialState, testEngine, Some(testTemplateId))
  }
}
