package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.logging.TripperLogger
import io.github.llm4s.tripper.mcp.MCPToolRegistry
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*

import scala.concurrent.duration.*

/**
 * POI Research Step implementation.
 * Uses WIO.runIO with parallel execution to research multiple POIs simultaneously.
 * Implements semaphore-based concurrency control and proper error handling.
 */
object POIResearchStep {

  /**
   * Default timeout for the entire POI research step (10 minutes).
   * This allows time for all parallel research operations to complete.
   */
  val DEFAULT_STEP_TIMEOUT: FiniteDuration = 10.minutes

  /**
   * Create a POI research step that calls the researcher LLM in parallel.
   * 
   * @param clients Pre-configured LLM clients
   * @return WIO step that researches POIs and updates state
   */
  def researchPOIs(clients: ConfiguredClients): WIO[State, POIResearchError, State] = {
    WIO.runIO[State] { (state: State) =>
      executePOIResearchWithTimeout(state, clients)
    }.handleEventWithError { (state, event) =>
      event match {
        case Event.AllPOIsResearched(poiFindings) =>
          Right(state.copy(poiFindings = Some(poiFindings), finalPlan = state.finalPlan))
        case Event.ErrorOccurred(error) =>
          Left(POIResearchError.InfrastructureError(error))
        case _ =>
          Left(POIResearchError.InfrastructureError(s"Unexpected event: $event"))
      }
    }.done
  }

  /**
   * Create a POI research step that calls the researcher LLM with MCP tools for enhanced research.
   * Uses real-time data from web search, Wikipedia, and other sources to improve research quality.
   * 
   * @param clients Pre-configured LLM clients
   * @param mcpToolRegistry Registry for MCP tools (web search, Wikipedia, etc.)
   * @return WIO step that researches POIs with MCP tools and updates state
   */
  def researchPOIsWithMCPTools(
    clients: ConfiguredClients,
    mcpToolRegistry: MCPToolRegistry
  ): WIO[State, POIResearchError, State] = {
    WIO.runIO[State] { (state: State) =>
      executePOIResearchWithMCPToolsTimeout(state, clients, mcpToolRegistry)
    }.handleEventWithError { (state, event) =>
      event match {
        case Event.AllPOIsResearched(poiFindings) =>
          Right(state.copy(poiFindings = Some(poiFindings), finalPlan = state.finalPlan))
        case Event.ErrorOccurred(error) =>
          Left(POIResearchError.InfrastructureError(error))
        case _ =>
          Left(POIResearchError.InfrastructureError(s"Unexpected event: $event"))
      }
    }.done
  }

  /**
   * Execute the POI research process with timeout and error handling.
   */
  private def executePOIResearchWithTimeout(
    state: State,
    clients: ConfiguredClients
  ): IO[Event] = {
    executePOIResearch(state, clients)
      .timeout(DEFAULT_STEP_TIMEOUT)
      .handleErrorWith { error =>
        TripperLogger.forWorkflow[IO].flatMap { logger =>
          logger.error(s"POI research step timed out or failed: ${error.getMessage}") *>
          IO.pure(Event.ErrorOccurred(s"POI research step failed: ${error.getMessage}"))
        }
      }
  }

  /**
   * Execute the MCP-enhanced POI research process with timeout and error handling.
   */
  private def executePOIResearchWithMCPToolsTimeout(
    state: State,
    clients: ConfiguredClients,
    mcpToolRegistry: MCPToolRegistry
  ): IO[Event] = {
    executePOIResearchWithMCPTools(state, clients, mcpToolRegistry)
      .timeout(DEFAULT_STEP_TIMEOUT)
      .handleErrorWith { error =>
        TripperLogger.forWorkflow[IO].flatMap { logger =>
          logger.error(s"MCP-enhanced POI research step timed out or failed: ${error.getMessage}") *>
          IO.pure(Event.ErrorOccurred(s"MCP-enhanced POI research step failed: ${error.getMessage}"))
        }
      }
  }

  /**
   * Execute POI research calling the parallel research service.
   */
  private def executePOIResearch(
    state: State,
    clients: ConfiguredClients
  ): IO[Event] = {
    state.itineraryIdeas match {
      case Some(itineraryIdeas) =>
        val pois = itineraryIdeas.pointsOfInterest
        val travelers = state.travelers
        
        for {
          logger <- TripperLogger.forWorkflow[IO]
          _ <- logger.info(s"Starting POI research step for workflow ${state.workflowId} with ${pois.length} POIs and ${travelers.length} travelers")
          
          result <- POIResearchService.researchPOIs(pois, travelers, clients)
          
          event <- result match {
            case Right(poiFindings) =>
              logger.info(s"Successfully completed POI research: ${poiFindings.findings.length} findings generated") *>
              IO.pure(Event.AllPOIsResearched(poiFindings))
            
            case Left(error) =>
              logger.error(s"POI research service failed: $error") *>
              IO.raiseError(new RuntimeException(s"Research service failure: $error"))
          }
        } yield event
        
      case None =>
        IO.raiseError(new RuntimeException("Itinerary ideas are required for POI research"))
    }
  }

  /**
   * Execute MCP-enhanced POI research calling the parallel research service with tools.
   */
  private def executePOIResearchWithMCPTools(
    state: State,
    clients: ConfiguredClients,
    mcpToolRegistry: MCPToolRegistry
  ): IO[Event] = {
    state.itineraryIdeas match {
      case Some(itineraryIdeas) =>
        val pois = itineraryIdeas.pointsOfInterest
        val travelers = state.travelers
        
        for {
          logger <- TripperLogger.forWorkflow[IO]
          _ <- logger.info(s"Starting MCP-enhanced POI research step for workflow ${state.workflowId} with ${pois.length} POIs and ${travelers.length} travelers")
          
          result <- POIResearchService.researchPOIsWithMCPTools(pois, travelers, clients, mcpToolRegistry)
          
          event <- result match {
            case Right(poiFindings) =>
              logger.info(s"Successfully completed MCP-enhanced POI research: ${poiFindings.findings.length} findings generated") *>
              IO.pure(Event.AllPOIsResearched(poiFindings))
            
            case Left(error) =>
              logger.error(s"MCP-enhanced POI research service failed: $error") *>
              IO.raiseError(new RuntimeException(s"MCP-enhanced research service failure: $error"))
          }
        } yield event
        
      case None =>
        IO.raiseError(new RuntimeException("Itinerary ideas are required for MCP-enhanced POI research"))
    }
  }
}

/**
 * Sealed trait for POI research errors.
 */
sealed trait POIResearchError {
  def message: String
}

object POIResearchError {

  /**
   * Required input data is missing.
   */
  case class MissingInput(message: String) extends POIResearchError

  /**
   * LLM call failed.
   */
  case class LLMFailure(message: String) extends POIResearchError

  /**
   * LLM output was invalid or couldn't be parsed.
   */
  case class InvalidOutput(message: String) extends POIResearchError

  /**
   * Network or infrastructure error.
   */
  case class InfrastructureError(message: String) extends POIResearchError

  /**
   * Timeout occurred during research.
   */
  case class TimeoutError(message: String) extends POIResearchError

  /**
   * Concurrency control error.
   */
  case class ConcurrencyError(message: String) extends POIResearchError
}
