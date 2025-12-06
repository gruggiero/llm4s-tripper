package io.github.llm4s.tripper.workflow

import cats.effect.IO
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.logging.TripperLogger
import io.github.llm4s.tripper.mcp.MCPClientManagerLike
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import io.github.llm4s.tripper.workflow.steps.*

import java.time.LocalDateTime
import scala.concurrent.duration.*

/**
 * Common supertype for all workflow step errors.
 * Enables WIO >>> composition with compatible error types.
 */
sealed trait WorkflowStepError extends Throwable {
  def stepName: String
  def description: String
  override def getMessage: String = s"$stepName Error: $description"
}

object WorkflowStepError {
  
  /**
   * Wrapper for POI Discovery errors.
   */
  case class POIDiscoveryStepError(error: io.github.llm4s.tripper.workflow.steps.POIDiscoveryError) extends WorkflowStepError {
    override def stepName: String = "POI Discovery"
    override def description: String = error.message
  }
  
  /**
   * Wrapper for POI Research errors.
   */
  case class POIResearchStepError(error: io.github.llm4s.tripper.workflow.steps.POIResearchError) extends WorkflowStepError {
    override def stepName: String = "POI Research"
    override def description: String = error.message
  }
  
  /**
   * Wrapper for Travel Plan Generation errors.
   */
  case class TravelPlanGenerationStepError(error: io.github.llm4s.tripper.workflow.steps.TravelPlanGenerationError) extends WorkflowStepError {
    override def stepName: String = "Travel Plan Generation"
    override def description: String = error.message
  }
  
  /**
   * Wrapper for Accommodation Discovery errors.
   */
  case class AccommodationDiscoveryStepError(error: io.github.llm4s.tripper.workflow.steps.AccommodationDiscoveryError) extends WorkflowStepError {
    override def stepName: String = "Accommodation Discovery"
    override def description: String = error.message
  }
  
  /**
   * Wrapper for Plan Finalization errors.
   */
  case class PlanFinalizationStepError(error: io.github.llm4s.tripper.workflow.steps.PlanFinalizationError) extends WorkflowStepError {
    override def stepName: String = "Plan Finalization"
    override def description: String = error.message
  }
}

/**
 * Unified workflow error type that encompasses all step-specific errors.
 * Provides a single error type for workflow-level error handling.
 */
sealed trait WorkflowError extends Throwable {
  def message: String
}

object WorkflowError {
  
  /**
   * Error from POI Discovery step.
   */
  case class POIDiscoveryWorkflowError(message: String, cause: Throwable) extends WorkflowError {
    override def getMessage: String = s"POI Discovery Error: $message"
  }
  
  /**
   * Error from POI Research step.
   */
  case class POIResearchWorkflowError(message: String, cause: Throwable) extends WorkflowError {
    override def getMessage: String = s"POI Research Error: $message"
  }
  
  /**
   * Error from Travel Plan Generation step.
   */
  case class TravelPlanGenerationWorkflowError(message: String, cause: Throwable) extends WorkflowError {
    override def getMessage: String = s"Travel Plan Generation Error: $message"
  }
  
  /**
   * Error from Accommodation Discovery step.
   */
  case class AccommodationDiscoveryWorkflowError(message: String, cause: Throwable) extends WorkflowError {
    override def getMessage: String = s"Accommodation Discovery Error: $message"
  }
  
  /**
   * Error from Plan Finalization step.
   */
  case class PlanFinalizationWorkflowError(message: String, cause: Throwable) extends WorkflowError {
    override def getMessage: String = s"Plan Finalization Error: $message"
  }
  
  /**
   * Error from workflow composition.
   */
  case class WorkflowCompositionError(message: String, timestamp: LocalDateTime) extends WorkflowError {
    override def getMessage: String = s"Workflow Composition Error: $message"
  }
  
  /**
   * Generic workflow error.
   */
  case class GenericWorkflowError(message: String, cause: Throwable) extends WorkflowError {
    override def getMessage: String = s"Workflow Error: $message"
  }
  
  // Error conversion methods for WIO composition - convert step errors to WorkflowStepError
  def fromPOIDiscoveryError(error: steps.POIDiscoveryError): WorkflowError = {
    POIDiscoveryWorkflowError(error.toString, new RuntimeException(error.toString))
  }
  
  def fromPOIResearchError(error: steps.POIResearchError): WorkflowError = {
    POIResearchWorkflowError(error.toString, new RuntimeException(error.toString))
  }
  
  def fromTravelPlanGenerationError(error: steps.TravelPlanGenerationError): WorkflowError = {
    TravelPlanGenerationWorkflowError(error.toString, new RuntimeException(error.toString))
  }
  
  def fromAccommodationDiscoveryError(error: steps.AccommodationDiscoveryError): WorkflowError = {
    AccommodationDiscoveryWorkflowError(error.toString, new RuntimeException(error.toString))
  }
  
  def fromPlanFinalizationError(error: steps.PlanFinalizationError): WorkflowError = {
    PlanFinalizationWorkflowError(error.toString, new RuntimeException(error.toString))
  }
}

/**
 * Workflow metrics for monitoring and observability.
 * Tracks execution times, success rates, and error patterns.
 */
final case class WorkflowMetrics(
  workflowId: String,
  totalExecutionTime: FiniteDuration,
  stepMetrics: Map[String, StepMetrics],
  success: Boolean,
  error: Option[WorkflowError]
)

final case class StepMetrics(
  stepName: String,
  executionTime: FiniteDuration,
  success: Boolean,
  error: Option[String]
)

/**
 * The SINGLE travel planning workflow using workflows4s.
 * 
 * ⚠️ IMPORTANT: This is the ONLY allowed workflow implementation.
 * All workflow execution MUST go through this object.
 * 
 * Default behavior: Uses REAL MCP tools and LLM
 * With --useMockData: Uses mock/simulated data
 * 
 * Reference: workflows4s-core-api.md Section 3.1 (Sequencing with >>>)
 */
object TravelPlanningWorkflow {

  val DEFAULT_WORKFLOW_TIMEOUT: FiniteDuration = 30.minutes

  /**
   * Concrete error type for workflow composition.
   * Case classes work better with .done than sealed trait subtypes.
   */
  case class TravelPlanningWorkflowError(message: String, cause: Throwable = null) extends Throwable

  /**
   * Union type for all step errors (internal use).
   * workflows4s uses union types for error composition with >>> operator.
   */
  type StepErrorUnion = POIDiscoveryError | POIResearchError | TravelPlanGenerationError | AccommodationDiscoveryError | PlanFinalizationError

  /**
   * Error handler step that converts step errors to a failed state with WorkflowError.
   * This allows the workflow to complete with error information in state.
   */
  private val handleStepError: WIO[(State, StepErrorUnion), Nothing, State] = {
    WIO.pure.makeFrom[(State, StepErrorUnion)].value { case (state, error) =>
      val errorMessage: String = error match {
        case e: POIDiscoveryError => s"POI Discovery failed: ${e.message}"
        case e: POIResearchError => s"POI Research failed: ${e.message}"
        case e: TravelPlanGenerationError => s"Travel Plan Generation failed: ${e.message}"
        case e: AccommodationDiscoveryError => s"Accommodation Discovery failed: ${e.message}"
        case e: PlanFinalizationError => s"Plan Finalization failed: ${e.message}"
      }
      state.copy(errors = state.errors :+ errorMessage, completed = true)
    }.named("Handle Step Error")
  }

  /**
   * Create the complete travel planning workflow with all steps composed.
   * Uses the >>> operator for proper workflows4s composition.
   * 
   * Steps: POI Discovery >>> POI Research >>> Plan Generation >>> Accommodation Discovery >>> Plan Finalization
   * 
   * Note: workflows4s doesn't have mapError, so we use handleErrorWith at the end
   * to convert step errors to state. This makes the error type Nothing.
   * 
   * @param stepProvider Provider for step implementations (real or mock)
   * @return Composed WIO workflow with error handling (error type is Nothing)
   */
  def createWorkflow(stepProvider: StepProvider): WIO[State, Nothing, State] = {
    // Compose all steps using >>> operator
    // Each step's output state becomes the next step's input state
    // Error types are automatically widened to the union type
    val composedSteps: WIO[State, StepErrorUnion, State] = 
      stepProvider.poiDiscoveryStep >>>
      stepProvider.poiResearchStep >>>
      stepProvider.travelPlanGenerationStep >>>
      stepProvider.accommodationDiscoveryStep >>>
      stepProvider.planFinalizationStep
    
    // Handle step errors by recording them in state and marking workflow complete
    // Then map the final state to mark it as successfully completed
    composedSteps
      .handleErrorWith(handleStepError)
      .map(state => if (state.errors.isEmpty) state.copy(completed = true) else state)
  }
  
    
  /**
   * Create workflow with REAL MCP tools (DEFAULT).
   * This is the production workflow.
   */
  def createRealWorkflow(
    mcpClientManager: MCPClientManagerLike,
    llmClients: ConfiguredClients
  ): IO[WIO[State, Nothing, State]] = {
    TripperLogger.forWorkflow[IO].map { logger =>
      val stepProvider = StepProvider.real(mcpClientManager, llmClients, logger)
      createWorkflow(stepProvider)
    }
  }

  /**
   * Create workflow with MOCK data.
   * Used when --useMockData flag is provided.
   */
  def createMockWorkflow(llmClients: ConfiguredClients): WIO[State, Nothing, State] = {
    val stepProvider = StepProvider.mock(llmClients)
    createWorkflow(stepProvider)
  }

  /**
   * Execute the workflow using workflows4s runtime.
   * 
   * @param initialState Initial workflow state
   * @param workflow The WIO workflow to execute (error type is Nothing after handleErrorWith)
   * @return IO containing final state or workflow error
   */
  def executeWorkflow(
    initialState: State,
    workflow: WIO[State, Nothing, State]
  ): IO[Either[WorkflowError, State]] = {
    import workflows4s.runtime.InMemorySyncRuntime
    import workflows4s.runtime.instanceengine.WorkflowInstanceEngine
    
    for {
      logger <- TripperLogger.forWorkflow[IO]
      _ <- logger.info(s"Executing workflows4s workflow: ${initialState.workflowId}")
      
      result <- IO {
        // Create sync runtime for immediate execution
        val engine = WorkflowInstanceEngine.basic()
        
        // The workflow already has error handling built in via handleErrorWith
        // provideInput makes it WIO.Initial (WIO[Any, Nothing, State, Ctx])
        val executableWorkflow: WIO.Initial = workflow.provideInput(initialState)
        
        val runtime = InMemorySyncRuntime.create[Ctx](
          workflow = executableWorkflow,
          initialState = initialState,
          engine = engine,
          templateId = s"travel-planning-${initialState.workflowId}"
        )
        
        // Create and execute instance
        val instance = runtime.createInstance(initialState.workflowId)
        instance.wakeup()
        
        instance.queryState()
      }
      
      _ <- logger.info(s"Workflow completed: ${result.workflowId}, completed: ${result.completed}")
      
    } yield {
      if (result.completed && result.errors.isEmpty) {
        Right(result)
      } else {
        Left(WorkflowError.GenericWorkflowError(
          s"Workflow completed with errors: ${result.errors.mkString(", ")}",
          new RuntimeException(result.errors.mkString("; "))
        ))
      }
    }
  }

  /**
   * Execute workflow with timeout.
   */
  def executeWithTimeout(
    initialState: State,
    workflow: WIO[State, Nothing, State],
    timeout: FiniteDuration = DEFAULT_WORKFLOW_TIMEOUT
  ): IO[Either[WorkflowError, State]] = {
    executeWorkflow(initialState, workflow)
      .timeoutTo(
        timeout,
        IO.pure(Left(WorkflowError.WorkflowCompositionError(
          s"Workflow timed out after ${timeout.toMinutes} minutes",
          java.time.LocalDateTime.now()
        )))
      )
  }
}
