package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.mcp.{MCPClientManagerLike, MCPToolRegistry, ToolRateLimiterConfig}
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import io.github.llm4s.tripper.workflow.WorkflowError
import org.typelevel.log4cats.Logger

/**
 * Request for POI research using LLM and web search tools.
 */
final case class RealPOIResearchRequest(
  pois: List[PointOfInterest],
  travelers: List[Traveler],
  destination: String,
  researchDepth: ResearchDepth = ResearchDepth.Standard
)

sealed trait ResearchDepth
object ResearchDepth {
  case object Quick extends ResearchDepth      // Basic info only
  case object Standard extends ResearchDepth   // Detailed info with reviews
  case object Deep extends ResearchDepth       // Comprehensive with history, tips
}

/**
 * Response containing researched POI information.
 */
final case class RealPOIResearchResponse(
  researchedPOIs: List[ResearchedPointOfInterest],
  sources: List[String],
  researchTimestamp: Long
)

/**
 * Real POI research step that uses LLM with MCP web search tools 
 * (Brave Search, Wikipedia) to gather detailed information about discovered POIs.
 *
 * This is a thin wrapper around POIResearchService that integrates
 * with the workflow state management and provides fallback mechanisms.
 */
object RealPOIResearchStep {

  /**
   * Create a real POI research workflow step.
   *
   * @param llmClients Pre-configured LLM clients for research
   * @param clientManager MCP client manager for web search tools
   * @param logger Logger for this step
   * @return Workflow function that researches POIs using LLM + MCP tools
   */
  def apply(
    llmClients: ConfiguredClients,
    clientManager: MCPClientManagerLike,
    logger: Logger[IO]
  ): TravelPlanningState => IO[Either[WorkflowError, TravelPlanningState]] = { (state: TravelPlanningState) =>
    (for {
      _ <- logger.info(s"Starting real POI research for ${state.travelBrief.map(_.to).getOrElse("unknown")}")
      
      // Extract POIs from itinerary ideas (from Step 1.1)
      pois <- IO.fromOption(
        state.itineraryIdeas.map(_.pointsOfInterest)
      )(WorkflowError.POIResearchWorkflowError("Missing POIs to research", new RuntimeException("No POIs found")))
      
      // Build research request
      request = RealPOIResearchRequest(
        pois = pois,
        travelers = state.travelers,
        destination = state.travelBrief.map(_.to).getOrElse("")
      )
      
      // Create MCP tool registry for web search
      mcpToolRegistry = new MCPToolRegistry(clientManager)
      
      // Execute research with MCP tools (uses existing POIResearchService)
      researchResult <- executeResearchWithMCPTools(request, llmClients, mcpToolRegistry, logger)
      
      // Update state with research findings
      updatedState = state.copy(
        poiFindings = Some(PointOfInterestFindings(researchResult.researchedPOIs))
      )
      
      _ <- logger.info(s"POI research completed: ${researchResult.researchedPOIs.length} POIs researched")
      
    } yield Right(updatedState))
    .handleErrorWith { error =>
      IO.pure(Left(WorkflowError.POIResearchWorkflowError(
        s"POI research failed: ${error.getMessage}",
        error
      )))
    }
  }

  private def executeResearchWithMCPTools(
    request: RealPOIResearchRequest,
    llmClients: ConfiguredClients,
    mcpToolRegistry: MCPToolRegistry,
    logger: Logger[IO]
  ): IO[RealPOIResearchResponse] = {
    for {
      _ <- logger.debug(s"Researching ${request.pois.length} POIs with MCP tools")
      
      // Use existing POIResearchService with MCP tools
      toolRateLimiters <- ToolRateLimiterConfig.createDefaultToolLimiters
      result <- POIResearchService.researchPOIsWithMCPTools(
        request.pois,
        request.travelers,
        llmClients,
        mcpToolRegistry,
        toolRateLimiters
      )
      
      // Convert result to response
      response <- result match {
        case Right(findings) =>
          IO.pure(RealPOIResearchResponse(
            researchedPOIs = findings.findings,
            sources = findings.findings.flatMap(_.links).map(_.url),
            researchTimestamp = System.currentTimeMillis()
          ))
        case Left(error) =>
          // Fallback to basic research without MCP tools
          logger.warn(s"MCP research failed, using fallback: $error") *>
          executeFallbackResearch(request, llmClients, logger)
      }
    } yield response
  }

  private def executeFallbackResearch(
    request: RealPOIResearchRequest,
    llmClients: ConfiguredClients,
    logger: Logger[IO]
  ): IO[RealPOIResearchResponse] = {
    for {
      _ <- logger.info("Executing fallback POI research without MCP tools")
      
      result <- POIResearchService.researchPOIs(
        request.pois,
        request.travelers,
        llmClients
      )
      
      response <- result match {
        case Right(findings) =>
          IO.pure(RealPOIResearchResponse(
            researchedPOIs = findings.findings,
            sources = List.empty,
            researchTimestamp = System.currentTimeMillis()
          ))
        case Left(error) =>
          IO.raiseError(new RuntimeException(s"Fallback research also failed: $error"))
      }
    } yield response
  }

  /**
   * Helper method to build a research request from workflow state.
   * Package-private for testing.
   */
  private[steps] def buildResearchRequest(
    pois: List[PointOfInterest],
    travelers: List[Traveler],
    destination: String
  ): RealPOIResearchRequest = {
    RealPOIResearchRequest(
      pois = pois,
      travelers = travelers,
      destination = destination,
      researchDepth = ResearchDepth.Standard
    )
  }
}
