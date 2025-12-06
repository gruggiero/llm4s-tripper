# Real Trip Planning - Technical Implementation Guide

## Overview

This document provides detailed technical specifications and implementation guidance for transforming llm4s-tripper into a production-ready real trip planning application.

**Target Audience**: Developers implementing the real workflow  
**Companion Document**: REAL_TRIP_PLANNING_ROADMAP.md  
**Architecture Style**: Functional programming with Cats Effect, immutable data structures

---

## Prerequisites: MCP Architecture Migration

### Background

The original implementation attempted to use the Docker MCP Gateway with SSE/HTTP transport. However, this approach has fundamental issues:

1. **SSE Protocol Complexity**: The Docker MCP Gateway's SSE transport requires persistent connections with session management that is difficult to implement correctly
2. **Streaming Transport Bug**: The gateway crashes with a segmentation fault when using `--transport=streaming`
3. **Session Endpoint Issues**: SSE session endpoints return 404 errors, indicating protocol incompatibilities

### Solution: Direct MCP Server Connection via Stdio

**llm4s already supports stdio transport**, which allows direct connection to MCP servers without a gateway. This is the same approach used by the Embabel tripper (Kotlin/Spring) and is proven to work reliably.

#### Key Benefits

1. **No gateway needed** - Direct connection to MCP servers
2. **Reliable stdio transport** - No SSE/HTTP protocol issues  
3. **Same approach as Embabel tripper** - Proven to work
4. **Already supported by llm4s** - `StdioTransportImpl` is fully implemented

### Prerequisite Task 0.1: Migrate to llm4s Native MCP Client

#### Objective

Replace the custom HTTP-based MCP client implementation with llm4s's native `MCPClientImpl` using stdio transport.

#### Files to Remove

1. `src/main/scala/io/github/llm4s/tripper/mcp/MCPClient.scala` - Custom HTTP client
2. `src/main/scala/io/github/llm4s/tripper/mcp/SSEMCPClient.scala` - SSE client with session management
3. `src/main/scala/io/github/llm4s/tripper/mcp/MCPTransport.scala` - Custom transport abstraction

#### Files to Create/Modify

1. **Create**: `src/main/scala/io/github/llm4s/tripper/mcp/MCPServerRegistry.scala`
2. **Modify**: `src/main/scala/io/github/llm4s/tripper/mcp/MCPConfig.scala`
3. **Modify**: `src/main/scala/io/github/llm4s/tripper/mcp/MCPToolRegistry.scala`

#### Implementation Details

**Step 0.1.1: Define MCP Server Configurations**

```scala
package io.github.llm4s.tripper.mcp

import org.llm4s.mcp.{MCPServerConfig, MCPClientImpl}
import scala.concurrent.duration._

/**
 * Registry of MCP servers available for the tripper application.
 * Uses llm4s native stdio transport for direct server communication.
 */
object MCPServerRegistry {

  /**
   * Google Maps MCP server for POI discovery and geocoding.
   * Requires GOOGLE_MAPS_API_KEY environment variable.
   */
  def googleMaps: MCPServerConfig = MCPServerConfig.stdio(
    name = "google-maps",
    command = Seq(
      "docker", "run", "-i", "--rm",
      "-e", s"GOOGLE_MAPS_API_KEY=${sys.env.getOrElse("GOOGLE_MAPS_API_KEY", "")}",
      "mcp/google-maps"
    ),
    timeout = 30.seconds
  )

  /**
   * Brave Search MCP server for web search capabilities.
   * Requires BRAVE_API_KEY environment variable.
   */
  def braveSearch: MCPServerConfig = MCPServerConfig.stdio(
    name = "brave-search",
    command = Seq(
      "docker", "run", "-i", "--rm",
      "-e", s"BRAVE_API_KEY=${sys.env.getOrElse("BRAVE_API_KEY", "")}",
      "mcp/brave-search"
    ),
    timeout = 30.seconds
  )

  /**
   * Wikipedia MCP server for research and information.
   */
  def wikipedia: MCPServerConfig = MCPServerConfig.stdio(
    name = "wikipedia",
    command = Seq("docker", "run", "-i", "--rm", "mcp/wikipedia-mcp"),
    timeout = 30.seconds
  )

  /**
   * Puppeteer MCP server for web scraping.
   */
  def puppeteer: MCPServerConfig = MCPServerConfig.stdio(
    name = "puppeteer",
    command = Seq(
      "docker", "run", "-i", "--rm",
      "-e", "DOCKER_CONTAINER=true",
      "mcp/puppeteer"
    ),
    timeout = 60.seconds
  )

  /**
   * Airbnb MCP server for accommodation search.
   */
  def airbnb: MCPServerConfig = MCPServerConfig.stdio(
    name = "openbnb-airbnb",
    command = Seq("docker", "run", "-i", "--rm", "mcp/openbnb-airbnb"),
    timeout = 30.seconds
  )

  /**
   * Fetch MCP server for HTTP requests.
   */
  def fetch: MCPServerConfig = MCPServerConfig.stdio(
    name = "fetch",
    command = Seq("docker", "run", "-i", "--rm", "mcp/fetch"),
    timeout = 30.seconds
  )

  /**
   * All available MCP servers.
   */
  val allServers: List[MCPServerConfig] = List(
    googleMaps,
    braveSearch,
    wikipedia,
    puppeteer,
    airbnb,
    fetch
  )
}
```

**Step 0.1.2: Create MCP Client Manager**

```scala
package io.github.llm4s.tripper.mcp

import cats.effect.{IO, Resource}
import cats.implicits._
import org.llm4s.mcp.{MCPClientImpl, MCPServerConfig}
import org.llm4s.toolapi.ToolFunction

/**
 * Manages multiple MCP client connections using llm4s native clients.
 */
class MCPClientManager private (
  clients: Map[String, MCPClientImpl]
) {

  /**
   * Get all available tools from all connected MCP servers.
   */
  def getAllTools: List[ToolFunction[_, _]] = {
    clients.values.flatMap(_.getTools()).toList
  }

  /**
   * Get tools from a specific MCP server.
   */
  def getToolsFromServer(serverName: String): Option[Seq[ToolFunction[_, _]]] = {
    clients.get(serverName).map(_.getTools())
  }

  /**
   * Get a specific client by server name.
   */
  def getClient(serverName: String): Option[MCPClientImpl] = {
    clients.get(serverName)
  }

  /**
   * Close all client connections.
   */
  def closeAll(): Unit = {
    clients.values.foreach(_.close())
  }
}

object MCPClientManager {

  /**
   * Create a managed resource for MCP clients.
   * Automatically initializes and closes connections.
   */
  def resource(configs: List[MCPServerConfig]): Resource[IO, MCPClientManager] = {
    Resource.make(
      IO.blocking {
        val clients = configs.flatMap { config =>
          val client = new MCPClientImpl(config)
          client.initialize() match {
            case Right(_) => 
              println(s"Successfully connected to MCP server: ${config.name}")
              Some(config.name -> client)
            case Left(error) =>
              println(s"Failed to connect to MCP server ${config.name}: $error")
              client.close()
              None
          }
        }.toMap
        new MCPClientManager(clients)
      }
    )(manager => IO.blocking(manager.closeAll()))
  }

  /**
   * Create manager with default servers for trip planning.
   */
  def defaultResource: Resource[IO, MCPClientManager] = {
    resource(List(
      MCPServerRegistry.googleMaps,
      MCPServerRegistry.braveSearch,
      MCPServerRegistry.wikipedia,
      MCPServerRegistry.airbnb
    ))
  }
}
```

**Step 0.1.3: Update MCPToolRegistry to Use Native Client**

```scala
package io.github.llm4s.tripper.mcp

import cats.effect.IO
import io.circe.Json
import org.llm4s.toolapi.ToolFunction

/**
 * Registry for MCP tools using llm4s native client.
 * Uses MCPClientManagerLike trait for testability.
 */
class MCPToolRegistry(clientManager: MCPClientManagerLike) {

  /**
   * List all available tools from connected MCP servers.
   */
  def listTools: IO[List[MCPTool]] = IO.blocking {
    clientManager.getAllTools.map { tool =>
      MCPTool(
        name = tool.name,
        description = tool.description,
        inputSchema = Json.obj() // Simplified - extract from tool definition
      )
    }
  }

  /**
   * Invoke a tool by name with given arguments.
   */
  def invokeTool(toolName: String, arguments: Json): IO[MCPToolResult] = IO.blocking {
    val allTools = clientManager.getAllTools
    allTools.find(_.name == toolName) match {
      case Some(tool) =>
        // Execute the tool using llm4s native execution
        val result = tool.asInstanceOf[ToolFunction[Any, Any]]
          .execute(arguments.noSpaces) // Pass JSON string as input
        MCPToolResult(
          content = result.toString,
          isError = false
        )
      case None =>
        MCPToolResult(
          content = s"Tool not found: $toolName",
          isError = true
        )
    }
  }
  
  /**
   * Get CompletionOptions with all available MCP tools for LLM tool calling.
   */
  def getCompletionOptions: IO[org.llm4s.llmconnect.model.CompletionOptions] = IO.delay {
    org.llm4s.llmconnect.model.CompletionOptions(
      temperature = 0.7,
      topP = 1.0,
      maxTokens = Some(4000),
      tools = clientManager.getAllTools  // Include MCP tools for LLM
    )
  }
}
```

### Prerequisite Task 0.2: Update Configuration

#### Objective

Simplify configuration to use environment variables for API keys instead of gateway URLs.

**Step 0.2.1: Update application.conf**

```hocon
# MCP Server Configuration (stdio-based, no gateway needed)
mcp {
  # Timeout for MCP server responses
  timeout = 30s
  
  # Servers to enable (comma-separated)
  enabled-servers = "google-maps,brave-search,wikipedia,airbnb"
  enabled-servers = ${?MCP_ENABLED_SERVERS}
}

# API Keys (required for respective MCP servers)
# These are passed to Docker containers as environment variables
api-keys {
  google-maps = ${?GOOGLE_MAPS_API_KEY}
  brave-search = ${?BRAVE_API_KEY}
  github = ${?GITHUB_PERSONAL_ACCESS_TOKEN}
}
```

**Step 0.2.2: Update Environment Variables**

Create `.env` file (DO NOT COMMIT):

```bash
# MCP Server API Keys
GOOGLE_MAPS_API_KEY=AIza...
BRAVE_API_KEY=BSA...
GITHUB_PERSONAL_ACCESS_TOKEN=ghp_...

# LLM Provider
OPENAI_API_KEY=sk-...
LLM_MODEL=gpt-4
LLM_PROVIDER=openai

# Feature Flags
USE_REAL_MCP=true
TRIPPER_ENV=production
```

### Prerequisite Task 0.3: Docker Image Preparation

#### Objective

Ensure all required MCP server Docker images are available.

**Step 0.3.1: Pull Required Images**

```bash
# Pull MCP server images
docker pull mcp/google-maps
docker pull mcp/brave-search
docker pull mcp/wikipedia-mcp
docker pull mcp/puppeteer
docker pull mcp/openbnb-airbnb
docker pull mcp/fetch
```

**Step 0.3.2: Verify Images Work**

```bash
# Test Google Maps MCP server
echo '{"jsonrpc":"2.0","id":"1","method":"initialize","params":{"protocolVersion":"2024-11-05","capabilities":{}}}' | \
  docker run -i --rm -e GOOGLE_MAPS_API_KEY=$GOOGLE_MAPS_API_KEY mcp/google-maps

# Test Wikipedia MCP server
echo '{"jsonrpc":"2.0","id":"1","method":"initialize","params":{"protocolVersion":"2024-11-05","capabilities":{}}}' | \
  docker run -i --rm mcp/wikipedia-mcp
```

---

## Architecture Principles

### Core Patterns

1. **Pure Functions**: All business logic in pure functions
2. **IO Monad**: Side effects wrapped in `cats.effect.IO`
3. **Immutable Data**: All domain objects immutable case classes
4. **Error Handling**: Use `Either[Error, Result]` for expected errors
5. **Composition**: Build complex workflows from simple steps
6. **Resource Management**: Use `Resource[IO, A]` for MCP client lifecycle

### Key Libraries

- **cats-effect**: Effect system and concurrency
- **llm4s**: LLM client abstraction AND native MCP client (stdio transport)
- **workflows4s**: Workflow orchestration
- **http4s**: HTTP client for API calls (LLM only, not MCP)
- **circe**: JSON parsing and serialization
- **pureconfig**: Configuration management

### MCP Architecture (Updated)

```
┌─────────────────────────────────────────────────────────────┐
│                    llm4s-tripper                            │
├─────────────────────────────────────────────────────────────┤
│  MCPClientManager                                           │
│  ├── MCPClientImpl (google-maps) ──► docker run mcp/google-maps
│  ├── MCPClientImpl (brave-search) ─► docker run mcp/brave-search
│  ├── MCPClientImpl (wikipedia) ────► docker run mcp/wikipedia-mcp
│  └── MCPClientImpl (airbnb) ───────► docker run mcp/openbnb-airbnb
│                                                             │
│  Transport: stdio (stdin/stdout via subprocess)             │
│  Protocol: JSON-RPC 2.0 over line-delimited JSON            │
└─────────────────────────────────────────────────────────────┘
```

---

## Phase 1: Real MCP-Powered Workflow Steps

### Task 1.1: Real POI Discovery Step

#### Objective
Replace `SimulatedPOIDiscoveryStep` with a real implementation that uses MCP tools to discover actual points of interest.

#### Files to Create/Modify

1. **Modify**: `src/main/scala/io/github/llm4s/tripper/workflow/steps/RealPOIDiscoveryStep.scala`
2. **Modify**: `src/main/scala/io/github/llm4s/tripper/workflow/TravelPlanningWorkflow.scala`
3. **Create**: `src/test/scala/io/github/llm4s/tripper/workflow/steps/RealPOIDiscoveryStepSpec.scala`

#### Implementation Details

**Step 1.1.1: Define POI Search Request**

```scala
package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain._
import io.github.llm4s.tripper.mcp.{MCPClientManagerLike, MCPClientLike}
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext._
import io.github.llm4s.tripper.workflow.WorkflowError
import org.typelevel.log4cats.Logger

final case class POISearchRequest(
  destination: String,
  categories: List[String],  // e.g., "restaurant", "museum", "park"
  radius: Int = 5000,  // meters
  maxResults: Int = 20
)
```

**Step 1.1.2: Implement Real POI Discovery with Native MCP Client**

```scala
object RealPOIDiscoveryStep {
  
  /**
   * Create a real POI discovery workflow step.
   *
   * @param clientManager MCP client manager (trait for testability)
   * @param logger Logger for this step
   * @return Workflow function that discovers POIs using real MCP tools
   */
  def apply(
    clientManager: MCPClientManagerLike,
    logger: Logger[IO]
  ): TravelPlanningState => IO[Either[WorkflowError, TravelPlanningState]] = { state =>
    for {
      _ <- logger.info(s"Starting real POI discovery for ${state.travelBrief.map(_.to).getOrElse("unknown")}")
      
      // Extract destination and traveler interests
      destination <- IO.fromOption(
        state.travelBrief.map(_.to)
      )(WorkflowError.POIDiscoveryWorkflowError("Missing travel destination", new RuntimeException("Missing destination")))
      
      interests = state.travelers.flatMap(_.interests)
      
      // Build search request
      searchRequest = buildSearchRequest(destination, interests)
      
      // Get Google Maps MCP client
      googleMapsClient = clientManager.getClient("google-maps")
      
      // Call MCP tool for POI search using native client
      pois <- googleMapsClient match {
        case Some(client) => searchPOIsWithNativeClient(client, searchRequest, logger)
        case None => 
          logger.warn("Google Maps MCP client not available, using fallback") *>
          IO.pure(List.empty[PointOfInterest])
      }
      
      // Filter and rank POIs based on traveler preferences
      rankedPOIs = rankPOIs(pois, state.travelers)
      
      // Create itinerary ideas
      itineraryIdeas = ItineraryIdeas(
        pointsOfInterest = rankedPOIs.take(15),
        overallTheme = Some(interests.headOption.getOrElse("exploration"))
      )
      
      _ <- logger.info(s"Discovered ${rankedPOIs.length} POIs")
      
    } yield Right(state.copy(itineraryIdeas = Some(itineraryIdeas)))
  }.handleErrorWith { error =>
    IO.pure(Left(WorkflowError.POIDiscoveryWorkflowError(
      s"POI discovery failed: ${error.getMessage}",
      error
    )))
  }
  
  private def searchPOIsWithNativeClient(
    client: MCPClientLike,
    request: POISearchRequest,
    logger: Logger[IO]
  ): IO[List[PointOfInterest]] = {
    IO.blocking {
      // Find the places_nearby tool from the client
      val tools = client.getTools()
      val placesTool = tools.find(_.name == "maps_search_places")
        .orElse(tools.find(_.name == "places_nearby"))
        .orElse(tools.find(_.name.contains("search")))
      
      placesTool match {
        case Some(tool) =>
          // Execute the tool with search parameters
          val args = ujson.Obj(
            "query" -> request.destination,
            "type" -> request.categories.headOption.getOrElse("tourist_attraction")
          )
          
          // Use llm4s tool execution
          tool.asInstanceOf[org.llm4s.toolapi.ToolFunction[ujson.Value, ujson.Value]]
            .execute(args) match {
              case result: ujson.Value =>
                parsePOIsFromResult(result)
              case _ => List.empty
            }
            
        case None =>
          println(s"No suitable POI search tool found. Available tools: ${tools.map(_.name).mkString(", ")}")
          List.empty
      }
    }
  }
  
  private def parsePOIsFromResult(result: ujson.Value): List[PointOfInterest] = {
    try {
      val places = result("places").arr.toList
      places.flatMap { place =>
        for {
          name <- place.obj.get("name").map(_.str)
          address <- place.obj.get("address").orElse(place.obj.get("formatted_address")).map(_.str)
        } yield PointOfInterest(
          name = name,
          category = place.obj.get("types").flatMap(_.arr.headOption).map(_.str).getOrElse("attraction"),
          description = place.obj.get("description").map(_.str),
          location = address,
          rating = place.obj.get("rating").map(_.num),
          estimatedDuration = 60,
          tags = place.obj.get("types").map(_.arr.map(_.str).toList).getOrElse(Nil)
        )
      }
    } catch {
      case e: Exception =>
        println(s"Failed to parse POI results: ${e.getMessage}")
        List.empty
    }
  }
  
  // ... rest of helper methods unchanged
}
```

**Step 1.1.3: Testing**

Create comprehensive tests in `RealPOIDiscoveryStepSpec.scala`:

```scala
class RealPOIDiscoveryStepSpec extends AnyFunSuite with Matchers {
  
  test("Real POI Discovery should discover POIs from Google Maps MCP") {
    // Test with real MCP client (requires GOOGLE_MAPS_API_KEY)
    MCPClientManager.resource(List(MCPServerRegistry.googleMaps)).use { manager =>
      val step = RealPOIDiscoveryStep(manager, testLogger)
      val result = step(testState).unsafeRunSync()
      result shouldBe a[Right[_, _]]
      result.toOption.get.itineraryIdeas.get.pointsOfInterest should not be empty
    }
  }
  
  test("Should handle missing MCP client gracefully") {
    // Test with empty manager
    val emptyManager = new MCPClientManager(Map.empty)
    val step = RealPOIDiscoveryStep(emptyManager, testLogger)
    val result = step(testState).unsafeRunSync()
    // Should succeed with empty POIs, not fail
    result shouldBe a[Right[_, _]]
  }
  
  test("Should rank POIs based on traveler interests") {
    // Test ranking algorithm
  }
}
```

**Step 1.1.4: Integration**

Modify `TravelPlanningWorkflow.scala` to use real step with native MCP client:

```scala
def createRealWorkflow(
  clientManager: MCPClientManager,
  llmClient: LLMClient
): IO[TravelPlanningWorkflow] = {
  for {
    logger <- TripperLogger.forWorkflow[IO]
  } yield TravelPlanningWorkflow(
    poiDiscovery = RealPOIDiscoveryStep(clientManager, logger),  // Uses native MCP
    poiResearch = RealPOIResearchStep(llmClient, clientManager, logger),
    // ... other steps
  )
}
```

---

### Task 1.2: RealPOIResearchStep (LLM + Web Search)

**Complexity**: Medium | **Time**: 2-3 days | **Priority**: CRITICAL

**Prerequisites**: 
- Task 1.1 (RealPOIDiscoveryStep) ✅
- ConfiguredClients for LLM access ✅
- MCPToolRegistry with web search tools ✅

**Objective**: Create a real POI research step that uses LLM with MCP web search tools (Brave Search, Wikipedia) to gather detailed information about discovered POIs.

#### Step 1.2.1: Request/Response Types

**File**: `src/main/scala/io/github/llm4s/tripper/workflow/steps/RealPOIResearchStep.scala`

```scala
package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain._
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.mcp.{MCPClientManagerLike, MCPToolRegistry}
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext._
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
```

#### Step 1.2.2: Implementation

```scala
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
  ): TravelPlanningState => IO[Either[WorkflowError, TravelPlanningState]] = { state =>
    for {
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
      
    } yield Right(updatedState)
  }.handleErrorWith { error =>
    IO.pure(Left(WorkflowError.POIResearchWorkflowError(
      s"POI research failed: ${error.getMessage}",
      error
    )))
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
      result <- POIResearchService.researchPOIsWithMCPTools(
        request.pois,
        request.travelers,
        llmClients,
        mcpToolRegistry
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
}
```

#### Step 1.2.3: Tests

**File**: `src/test/scala/io/github/llm4s/tripper/workflow/steps/RealPOIResearchStepSpec.scala`

```scala
class RealPOIResearchStepSpec extends AnyFreeSpec with Matchers {

  "RealPOIResearchStep" - {
    "should research POIs using MCP web search tools" in {
      // Test with mock MCP client that returns web search results
    }
    
    "should fallback to basic research when MCP tools fail" in {
      // Test fallback mechanism
    }
    
    "should handle empty POI list gracefully" in {
      // Test edge case
    }
    
    "should aggregate sources from multiple research calls" in {
      // Test source aggregation
    }
  }
}
```

#### Success Criteria for Task 1.2

| Criteria | Description | Verification |
|----------|-------------|--------------|
| **MCP Tool Integration** | Uses Brave Search and Wikipedia MCP tools | Check logs show MCP tool calls |
| **LLM Research** | LLM generates detailed POI descriptions | Verify response contains descriptions |
| **Fallback Mechanism** | Falls back to basic research on MCP failure | Test with mock failing MCP client |
| **State Update** | Updates `poiFindings` in workflow state | Assert state contains findings |
| **Error Handling** | Returns `Left(WorkflowError)` on failure | Test error scenarios |
| **Compilation** | Code compiles without errors | `sbt compile` succeeds |
| **Tests Pass** | All unit tests pass | `sbt test` succeeds |

---

### Task 1.3: RealTravelPlanGenerationStep (LLM Itinerary)

**Complexity**: Medium | **Time**: 2-3 days | **Priority**: CRITICAL

**Prerequisites**: 
- Task 1.2 (RealPOIResearchStep) ✅
- ConfiguredClients for LLM access ✅

**Objective**: Create a real travel plan generation step that uses LLM to create a detailed day-by-day itinerary based on researched POIs.

#### Step 1.3.1: Request/Response Types

**File**: `src/main/scala/io/github/llm4s/tripper/workflow/steps/RealTravelPlanGenerationStep.scala`

```scala
package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain._
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext._
import io.github.llm4s.tripper.workflow.WorkflowError
import org.typelevel.log4cats.Logger

/**
 * Request for travel plan generation.
 */
final case class RealPlanGenerationRequest(
  travelBrief: TravelBrief,
  travelers: List[Traveler],
  researchedPOIs: List[ResearchedPointOfInterest],
  preferences: PlanPreferences = PlanPreferences.default
)

final case class PlanPreferences(
  pacePreference: PacePreference = PacePreference.Moderate,
  mealInclusionLevel: MealInclusionLevel = MealInclusionLevel.MainMeals,
  transportPreference: TransportPreference = TransportPreference.Mixed
)

object PlanPreferences {
  val default: PlanPreferences = PlanPreferences()
}

sealed trait PacePreference
object PacePreference {
  case object Relaxed extends PacePreference
  case object Moderate extends PacePreference
  case object Intensive extends PacePreference
}

sealed trait MealInclusionLevel
object MealInclusionLevel {
  case object None extends MealInclusionLevel
  case object MainMeals extends MealInclusionLevel
  case object AllMeals extends MealInclusionLevel
}

sealed trait TransportPreference
object TransportPreference {
  case object Walking extends TransportPreference
  case object PublicTransport extends TransportPreference
  case object Mixed extends TransportPreference
}

/**
 * Response containing generated travel plan.
 */
final case class RealPlanGenerationResponse(
  proposedPlan: ProposedTravelPlan,
  generationTimestamp: Long
)
```

#### Step 1.3.2: Implementation

```scala
object RealTravelPlanGenerationStep {

  /**
   * Create a real travel plan generation workflow step.
   *
   * @param llmClients Pre-configured LLM clients for plan generation
   * @param logger Logger for this step
   * @return Workflow function that generates travel plans using LLM
   */
  def apply(
    llmClients: ConfiguredClients,
    logger: Logger[IO]
  ): TravelPlanningState => IO[Either[WorkflowError, TravelPlanningState]] = { state =>
    for {
      _ <- logger.info(s"Starting real travel plan generation for ${state.travelBrief.map(_.to).getOrElse("unknown")}")
      
      // Extract required data from state
      travelBrief <- IO.fromOption(state.travelBrief)(
        WorkflowError.PlanGenerationWorkflowError("Missing travel brief", new RuntimeException("No travel brief"))
      )
      
      poiFindings <- IO.fromOption(state.poiFindings)(
        WorkflowError.PlanGenerationWorkflowError("Missing POI findings", new RuntimeException("No POI findings"))
      )
      
      // Build generation request
      request = RealPlanGenerationRequest(
        travelBrief = travelBrief,
        travelers = state.travelers,
        researchedPOIs = poiFindings.findings
      )
      
      // Generate plan using LLM (uses existing TravelPlanGenerationService)
      result <- TravelPlanGenerationService.generateTravelPlan(
        travelBrief,
        state.travelers,
        poiFindings,
        llmClients
      )
      
      // Update state with proposed plan
      updatedState <- result match {
        case Right(proposedPlan) =>
          IO.pure(state.copy(proposedPlan = Some(proposedPlan)))
        case Left(error) =>
          IO.raiseError(new RuntimeException(s"Plan generation failed: $error"))
      }
      
      _ <- logger.info(s"Travel plan generated: ${updatedState.proposedPlan.map(_.days.length).getOrElse(0)} days planned")
      
    } yield Right(updatedState)
  }.handleErrorWith { error =>
    IO.pure(Left(WorkflowError.PlanGenerationWorkflowError(
      s"Travel plan generation failed: ${error.getMessage}",
      error
    )))
  }
}
```

#### Success Criteria for Task 1.3

| Criteria | Description | Verification |
|----------|-------------|--------------|
| **LLM Integration** | Uses planner LLM client for generation | Check logs show LLM calls |
| **Day-by-Day Plan** | Generates multi-day itinerary | Verify plan has correct number of days |
| **POI Integration** | Incorporates researched POIs into plan | Assert POIs appear in daily activities |
| **Traveler Preferences** | Considers traveler interests | Verify activities match interests |
| **State Update** | Updates `proposedPlan` in workflow state | Assert state contains plan |
| **Error Handling** | Returns `Left(WorkflowError)` on failure | Test error scenarios |
| **Compilation** | Code compiles without errors | `sbt compile` succeeds |
| **Tests Pass** | All unit tests pass | `sbt test` succeeds |

---

### Task 1.4: RealAccommodationDiscoveryStep (MCP Accommodation Tools)

**Complexity**: Medium | **Time**: 2-3 days | **Priority**: HIGH

**Prerequisites**: 
- Task 1.3 (RealTravelPlanGenerationStep) ✅
- MCPClientManager with Airbnb/accommodation MCP server ✅

**Objective**: Create a real accommodation discovery step that uses MCP tools (OpenBnB/Airbnb) to find suitable accommodations based on the travel plan.

#### Step 1.4.1: Request/Response Types

**File**: `src/main/scala/io/github/llm4s/tripper/workflow/steps/RealAccommodationDiscoveryStep.scala`

```scala
package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain._
import io.github.llm4s.tripper.mcp.MCPClientManagerLike
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext._
import io.github.llm4s.tripper.workflow.WorkflowError
import org.typelevel.log4cats.Logger

/**
 * Request for accommodation discovery.
 */
final case class RealAccommodationRequest(
  destination: String,
  checkInDate: java.time.LocalDate,
  checkOutDate: java.time.LocalDate,
  guests: Int,
  preferences: AccommodationPreferences = AccommodationPreferences.default
)

final case class AccommodationPreferences(
  propertyTypes: List[PropertyType] = List(PropertyType.Apartment, PropertyType.Hotel),
  minRating: Double = 4.0,
  maxPricePerNight: Option[Double] = None,
  amenities: List[String] = List.empty
)

object AccommodationPreferences {
  val default: AccommodationPreferences = AccommodationPreferences()
}

sealed trait PropertyType
object PropertyType {
  case object Apartment extends PropertyType
  case object Hotel extends PropertyType
  case object House extends PropertyType
  case object Villa extends PropertyType
  case object Hostel extends PropertyType
}

/**
 * Response containing discovered accommodations.
 */
final case class RealAccommodationResponse(
  accommodations: List[Stay],
  searchTimestamp: Long
)
```

#### Step 1.4.2: Implementation

```scala
object RealAccommodationDiscoveryStep {

  private val OPENBNB_SERVER = "openbnb-airbnb"

  /**
   * Create a real accommodation discovery workflow step.
   *
   * @param clientManager MCP client manager for accommodation tools
   * @param logger Logger for this step
   * @return Workflow function that discovers accommodations using MCP tools
   */
  def apply(
    clientManager: MCPClientManagerLike,
    logger: Logger[IO]
  ): TravelPlanningState => IO[Either[WorkflowError, TravelPlanningState]] = { state =>
    for {
      _ <- logger.info(s"Starting real accommodation discovery for ${state.travelBrief.map(_.to).getOrElse("unknown")}")
      
      // Extract required data from state
      travelBrief <- IO.fromOption(state.travelBrief)(
        WorkflowError.AccommodationWorkflowError("Missing travel brief", new RuntimeException("No travel brief"))
      )
      
      proposedPlan <- IO.fromOption(state.proposedPlan)(
        WorkflowError.AccommodationWorkflowError("Missing proposed plan", new RuntimeException("No proposed plan"))
      )
      
      // Build accommodation request
      request = RealAccommodationRequest(
        destination = travelBrief.to,
        checkInDate = travelBrief.startDate,
        checkOutDate = travelBrief.endDate,
        guests = state.travelers.length
      )
      
      // Search accommodations using MCP tools
      accommodations <- searchAccommodationsWithMCP(request, clientManager, logger)
      
      // Update state with accommodations
      updatedState = state.copy(accommodations = accommodations)
      
      _ <- logger.info(s"Accommodation discovery completed: ${accommodations.length} options found")
      
    } yield Right(updatedState)
  }.handleErrorWith { error =>
    IO.pure(Left(WorkflowError.AccommodationWorkflowError(
      s"Accommodation discovery failed: ${error.getMessage}",
      error
    )))
  }

  private def searchAccommodationsWithMCP(
    request: RealAccommodationRequest,
    clientManager: MCPClientManagerLike,
    logger: Logger[IO]
  ): IO[List[Stay]] = {
    clientManager.getClient(OPENBNB_SERVER) match {
      case Some(client) =>
        for {
          _ <- logger.debug(s"Searching accommodations in ${request.destination} via OpenBnB MCP")
          
          tools = client.getTools()
          searchTool <- IO.fromOption(
            tools.find(_.name == "airbnb_search")
          )(new RuntimeException("airbnb_search tool not found"))
          
          // Build search arguments
          searchArgs = ujson.Obj(
            "location" -> request.destination,
            "checkin" -> request.checkInDate.toString,
            "checkout" -> request.checkOutDate.toString,
            "adults" -> request.guests
          )
          
          // Execute search
          result <- IO.fromEither(searchTool.execute(searchArgs))
          
          // Parse accommodations from result
          accommodations = parseAccommodationsFromResult(result, logger)
          
        } yield accommodations
        
      case None =>
        logger.warn(s"OpenBnB MCP server not available, using fallback") *>
        IO.pure(createFallbackAccommodations(request))
    }
  }

  private def parseAccommodationsFromResult(
    result: ujson.Value,
    logger: Logger[IO]
  ): List[Stay] = {
    try {
      // Extract JSON from MCP response format (content[0].text)
      val content = result("content").arr
      val jsonStr = if (content.nonEmpty && content(0).obj.get("type").map(_.str).contains("text")) {
        content(0)("text").str
      } else {
        result.render()
      }
      
      val listings = ujson.read(jsonStr)("listings").arr.toList
      listings.flatMap { listing =>
        for {
          name <- listing.obj.get("name").map(_.str)
          price <- listing.obj.get("price").flatMap(_.obj.get("total")).map(_.num)
        } yield Stay(
          name = name,
          location = listing.obj.get("location").map(_.str).getOrElse(""),
          checkIn = java.time.LocalDate.now(),
          checkOut = java.time.LocalDate.now().plusDays(1),
          pricePerNight = price,
          rating = listing.obj.get("rating").map(_.num).getOrElse(0.0),
          amenities = listing.obj.get("amenities").map(_.arr.map(_.str).toList).getOrElse(List.empty)
        )
      }
    } catch {
      case e: Exception =>
        List.empty
    }
  }

  private def createFallbackAccommodations(request: RealAccommodationRequest): List[Stay] = {
    List(
      Stay(
        name = s"Central ${request.destination} Hotel",
        location = s"City Center, ${request.destination}",
        checkIn = request.checkInDate,
        checkOut = request.checkOutDate,
        pricePerNight = 150.0,
        rating = 4.5,
        amenities = List("WiFi", "Breakfast", "Air Conditioning")
      )
    )
  }
}
```

#### Success Criteria for Task 1.4

| Criteria | Description | Verification |
|----------|-------------|--------------|
| **MCP Tool Integration** | Uses OpenBnB/Airbnb MCP tools | Check logs show MCP tool calls |
| **Real Listings** | Returns actual accommodation listings | Verify listings have real names/prices |
| **Date Handling** | Uses correct check-in/check-out dates | Assert dates match travel brief |
| **Guest Count** | Searches for correct number of guests | Verify search parameters |
| **Fallback Mechanism** | Falls back when MCP unavailable | Test with mock unavailable MCP |
| **State Update** | Updates `accommodations` in workflow state | Assert state contains accommodations |
| **Error Handling** | Returns `Left(WorkflowError)` on failure | Test error scenarios |
| **Compilation** | Code compiles without errors | `sbt compile` succeeds |
| **Tests Pass** | All unit tests pass | `sbt test` succeeds |

---

### Task 1.5: RealPlanFinalizationStep (LLM Final Polish)

**Complexity**: Low | **Time**: 1-2 days | **Priority**: HIGH

**Prerequisites**: 
- Task 1.4 (RealAccommodationDiscoveryStep) ✅
- ConfiguredClients for LLM access ✅

**Objective**: Create a real plan finalization step that uses LLM to polish the final travel plan, add practical tips, and ensure consistency.

#### Step 1.5.1: Request/Response Types

**File**: `src/main/scala/io/github/llm4s/tripper/workflow/steps/RealPlanFinalizationStep.scala`

```scala
package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain._
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext._
import io.github.llm4s.tripper.workflow.WorkflowError
import org.typelevel.log4cats.Logger

/**
 * Request for plan finalization.
 */
final case class RealFinalizationRequest(
  proposedPlan: ProposedTravelPlan,
  accommodations: List[Stay],
  travelers: List[Traveler],
  addPracticalTips: Boolean = true,
  addBudgetEstimate: Boolean = true
)

/**
 * Response containing finalized travel plan.
 */
final case class RealFinalizationResponse(
  finalPlan: TravelPlan,
  finalizationTimestamp: Long
)
```

#### Step 1.5.2: Implementation

```scala
object RealPlanFinalizationStep {

  /**
   * Create a real plan finalization workflow step.
   *
   * @param llmClients Pre-configured LLM clients for finalization
   * @param logger Logger for this step
   * @return Workflow function that finalizes travel plans using LLM
   */
  def apply(
    llmClients: ConfiguredClients,
    logger: Logger[IO]
  ): TravelPlanningState => IO[Either[WorkflowError, TravelPlanningState]] = { state =>
    for {
      _ <- logger.info(s"Starting real plan finalization for ${state.travelBrief.map(_.to).getOrElse("unknown")}")
      
      // Extract required data from state
      proposedPlan <- IO.fromOption(state.proposedPlan)(
        WorkflowError.FinalizationWorkflowError("Missing proposed plan", new RuntimeException("No proposed plan"))
      )
      
      travelBrief <- IO.fromOption(state.travelBrief)(
        WorkflowError.FinalizationWorkflowError("Missing travel brief", new RuntimeException("No travel brief"))
      )
      
      // Build finalization request
      request = RealFinalizationRequest(
        proposedPlan = proposedPlan,
        accommodations = state.accommodations,
        travelers = state.travelers
      )
      
      // Finalize plan using LLM (uses existing PlanFinalizationStep logic)
      finalPlan <- finalizePlanWithLLM(request, travelBrief, llmClients, logger)
      
      // Update state with final plan and mark as completed
      updatedState = state.copy(
        finalPlan = Some(finalPlan),
        completed = true
      )
      
      _ <- logger.info(s"Plan finalization completed: ${finalPlan.days.length} days, ${finalPlan.totalBudget} budget")
      
    } yield Right(updatedState)
  }.handleErrorWith { error =>
    IO.pure(Left(WorkflowError.FinalizationWorkflowError(
      s"Plan finalization failed: ${error.getMessage}",
      error
    )))
  }

  private def finalizePlanWithLLM(
    request: RealFinalizationRequest,
    travelBrief: TravelBrief,
    llmClients: ConfiguredClients,
    logger: Logger[IO]
  ): IO[TravelPlan] = {
    for {
      _ <- logger.debug("Generating final travel plan with LLM polish")
      
      // Build prompt for LLM finalization
      prompt = buildFinalizationPrompt(request, travelBrief)
      
      // Call LLM for final polish and tips
      completion <- IO.fromEither(
        llmClients.plannerClient.complete(
          llmClients.plannerOptions.copy(
            messages = List(
              org.llm4s.llmconnect.model.Message.system(
                "You are a travel planning expert. Finalize the travel plan with practical tips and ensure consistency."
              ),
              org.llm4s.llmconnect.model.Message.user(prompt)
            )
          )
        )
      )
      
      // Parse and enhance the plan
      finalPlan = enhancePlanWithLLMResponse(request, completion.content, travelBrief)
      
    } yield finalPlan
  }

  private def buildFinalizationPrompt(
    request: RealFinalizationRequest,
    travelBrief: TravelBrief
  ): String = {
    s"""
    |Please finalize this travel plan for ${travelBrief.to}:
    |
    |Trip Duration: ${travelBrief.startDate} to ${travelBrief.endDate}
    |Travelers: ${request.travelers.map(_.name).mkString(", ")}
    |
    |Proposed Itinerary:
    |${request.proposedPlan.days.zipWithIndex.map { case (day, i) =>
      s"Day ${i + 1}: ${day.activities.map(_.name).mkString(", ")}"
    }.mkString("\n")}
    |
    |Accommodations:
    |${request.accommodations.map(a => s"- ${a.name} (${a.location})").mkString("\n")}
    |
    |Please provide:
    |1. Any timing adjustments for better flow
    |2. Practical tips for each day
    |3. Estimated budget breakdown
    |4. Packing suggestions
    |5. Local customs or etiquette tips
    """.stripMargin
  }

  private def enhancePlanWithLLMResponse(
    request: RealFinalizationRequest,
    llmResponse: String,
    travelBrief: TravelBrief
  ): TravelPlan = {
    // Create final plan from proposed plan + accommodations + LLM enhancements
    TravelPlan(
      id = java.util.UUID.randomUUID().toString,
      destination = travelBrief.to,
      startDate = travelBrief.startDate,
      endDate = travelBrief.endDate,
      days = request.proposedPlan.days.map { day =>
        DayPlan(
          date = day.date,
          activities = day.activities,
          meals = day.meals,
          notes = Some(s"${day.notes.getOrElse("")}\n\nTips: See finalization notes")
        )
      },
      accommodations = request.accommodations,
      totalBudget = calculateTotalBudget(request),
      practicalTips = extractTipsFromLLMResponse(llmResponse),
      packingList = extractPackingListFromLLMResponse(llmResponse)
    )
  }

  private def calculateTotalBudget(request: RealFinalizationRequest): Double = {
    val accommodationCost = request.accommodations.map(_.pricePerNight).sum * 
      request.proposedPlan.days.length
    val activityCost = request.proposedPlan.days.flatMap(_.activities).map(_.estimatedCost).sum
    val mealCost = request.proposedPlan.days.length * 50.0 * request.travelers.length
    
    accommodationCost + activityCost + mealCost
  }

  private def extractTipsFromLLMResponse(response: String): List[String] = {
    // Extract practical tips from LLM response
    response.split("\n")
      .filter(_.trim.startsWith("-") || _.trim.startsWith("•"))
      .map(_.trim.stripPrefix("-").stripPrefix("•").trim)
      .filter(_.nonEmpty)
      .toList
  }

  private def extractPackingListFromLLMResponse(response: String): List[String] = {
    // Extract packing suggestions from LLM response
    val packingSection = response.toLowerCase.indexOf("packing")
    if (packingSection >= 0) {
      response.substring(packingSection)
        .split("\n")
        .filter(_.trim.startsWith("-") || _.trim.startsWith("•"))
        .map(_.trim.stripPrefix("-").stripPrefix("•").trim)
        .filter(_.nonEmpty)
        .take(10)
        .toList
    } else {
      List.empty
    }
  }
}
```

#### Success Criteria for Task 1.5

| Criteria | Description | Verification |
|----------|-------------|--------------|
| **LLM Integration** | Uses planner LLM for final polish | Check logs show LLM calls |
| **Plan Enhancement** | Adds practical tips and suggestions | Verify plan has tips |
| **Budget Calculation** | Calculates total trip budget | Assert budget is calculated |
| **Accommodation Integration** | Includes accommodations in final plan | Verify accommodations in plan |
| **State Completion** | Sets `completed = true` in state | Assert state is completed |
| **State Update** | Updates `finalPlan` in workflow state | Assert state contains final plan |
| **Error Handling** | Returns `Left(WorkflowError)` on failure | Test error scenarios |
| **Compilation** | Code compiles without errors | `sbt compile` succeeds |
| **Tests Pass** | All unit tests pass | `sbt test` succeeds |

---

## Task 1.6: Complete Real Workflow Integration (REVISED)

**Complexity**: High | **Time**: 3-4 days | **Priority**: CRITICAL

**Prerequisites**: 
- Tasks 1.1-1.5 all completed ✅

### ⚠️ IMPORTANT: Architecture Correction

**The previous Task 1.6 implementation was incorrect.** It created a separate workflow chain that bypassed the workflows4s infrastructure entirely. 

**The correct approach is:**
1. Create a **single workflows4s WIO workflow** that composes all steps using the `>>>` operator
2. The WIO steps should use **real MCP tools by default**
3. When `--useMockData` flag is provided, the workflow uses mock/simulated data instead
4. **There is only ONE allowed workflow** - the workflows4s WIO workflow defined in `TravelPlanningWorkflow`

**Default behavior change:**
- **Default (no flags)**: Uses real MCP servers and real LLM calls
- **`--useMockData` flag**: Uses simulated/mock data for development and testing

---

### Objective

Create a proper workflows4s WIO workflow that:
1. Composes all 5 steps using the `>>>` operator
2. Uses real MCP tools and LLM by default
3. Supports mock data mode via `--useMockData` CLI flag
4. Is the **single source of truth** for workflow execution

---

### Step 1.6.1: Create Step Provider Abstraction

**File**: `src/main/scala/io/github/llm4s/tripper/workflow/steps/StepProvider.scala`

Create an abstraction that provides either real or mock step implementations:

```scala
package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.mcp.MCPClientManagerLike
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import org.typelevel.log4cats.Logger

/**
 * Provides step implementations based on execution mode.
 * This is the single abstraction point for switching between real and mock data.
 */
trait StepProvider {
  def poiDiscoveryStep: WIO[State, POIDiscoveryError, State]
  def poiResearchStep: WIO[State, POIResearchError, State]
  def travelPlanGenerationStep: WIO[State, TravelPlanGenerationError, State]
  def accommodationDiscoveryStep: WIO[State, AccommodationDiscoveryError, State]
  def planFinalizationStep: WIO[State, PlanFinalizationError, State]
}

object StepProvider {

  /**
   * Create a StepProvider that uses REAL MCP tools and LLM.
   * This is the DEFAULT production mode.
   */
  def real(
    mcpClientManager: MCPClientManagerLike,
    llmClients: ConfiguredClients,
    logger: Logger[IO]
  ): StepProvider = new StepProvider {
    
    override def poiDiscoveryStep: WIO[State, POIDiscoveryError, State] = 
      RealPOIDiscoveryWIOStep.discoverPOIs(mcpClientManager, logger)
    
    override def poiResearchStep: WIO[State, POIResearchError, State] = 
      RealPOIResearchWIOStep.researchPOIs(llmClients, mcpClientManager, logger)
    
    override def travelPlanGenerationStep: WIO[State, TravelPlanGenerationError, State] = 
      RealTravelPlanGenerationWIOStep.generatePlan(llmClients, logger)
    
    override def accommodationDiscoveryStep: WIO[State, AccommodationDiscoveryError, State] = 
      RealAccommodationDiscoveryWIOStep.findAccommodations(mcpClientManager, logger)
    
    override def planFinalizationStep: WIO[State, PlanFinalizationError, State] = 
      RealPlanFinalizationWIOStep.finalizePlan(llmClients, logger)
  }

  /**
   * Create a StepProvider that uses MOCK data.
   * Used when --useMockData flag is provided.
   */
  def mock(llmClients: ConfiguredClients): StepProvider = new StepProvider {
    
    override def poiDiscoveryStep: WIO[State, POIDiscoveryError, State] = 
      POIDiscoveryStep.discoverPOIs(llmClients)
    
    override def poiResearchStep: WIO[State, POIResearchError, State] = 
      POIResearchStep.researchPOIs(llmClients)
    
    override def travelPlanGenerationStep: WIO[State, TravelPlanGenerationError, State] = 
      TravelPlanGenerationStep.generatePlan(llmClients)
    
    override def accommodationDiscoveryStep: WIO[State, AccommodationDiscoveryError, State] = 
      AccommodationDiscoveryStep.findAccommodations(llmClients)
    
    override def planFinalizationStep: WIO[State, PlanFinalizationError, State] = 
      PlanFinalizationStep.finalizePlan(llmClients)
  }
}
```

---

### Step 1.6.2: Create WIO-Based Real Step Wrappers

For each Real*Step, create a WIO wrapper that integrates with workflows4s.

**File**: `src/main/scala/io/github/llm4s/tripper/workflow/steps/RealPOIDiscoveryWIOStep.scala`

```scala
package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.mcp.MCPClientManagerLike
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import org.typelevel.log4cats.Logger

/**
 * WIO wrapper for RealPOIDiscoveryStep.
 * Integrates real MCP-based POI discovery with workflows4s.
 * 
 * Reference: workflows4s-core-api.md Section 2.3 (RunIO Builder)
 */
object RealPOIDiscoveryWIOStep {

  /**
   * Create a WIO step that discovers POIs using real MCP Google Maps.
   */
  def discoverPOIs(
    mcpClientManager: MCPClientManagerLike,
    logger: Logger[IO]
  ): WIO[State, POIDiscoveryError, State] = {
    
    // Get the underlying real step function
    val realStep = RealPOIDiscoveryStep(mcpClientManager, logger)
    
    WIO.runIO[State] { (state: State) =>
      for {
        _ <- logger.info(s"[WIO] Starting real POI discovery for workflow ${state.workflowId}")
        result <- realStep(state)
        event <- result match {
          case Right(newState) =>
            logger.info(s"[WIO] Real POI discovery completed: ${newState.itineraryIdeas.map(_.pointsOfInterest.length).getOrElse(0)} POIs") *>
            IO.pure(Event.POIsDiscovered(newState.itineraryIdeas.getOrElse(
              ItineraryIdeas(pointsOfInterest = List.empty, overallTheme = None)
            )))
          case Left(error) =>
            logger.error(s"[WIO] Real POI discovery failed: ${error.message}") *>
            IO.pure(Event.ErrorOccurred(error.message))
        }
      } yield event
    }.handleEventWithError { (state, event) =>
      event match {
        case Event.POIsDiscovered(itineraryIdeas) =>
          Right(state.copy(itineraryIdeas = Some(itineraryIdeas)))
        case Event.ErrorOccurred(error) =>
          Left(POIDiscoveryError.InfrastructureError(error))
        case _ =>
          Left(POIDiscoveryError.InfrastructureError(s"Unexpected event: $event"))
      }
    }.named("Real POI Discovery (MCP Google Maps)")
  }
}
```

**Repeat similar pattern for:**
- `RealPOIResearchWIOStep.scala`
- `RealTravelPlanGenerationWIOStep.scala`
- `RealAccommodationDiscoveryWIOStep.scala`
- `RealPlanFinalizationWIOStep.scala`

---

### Step 1.6.3: Update TravelPlanningWorkflow with Proper WIO Composition

**File**: `src/main/scala/io/github/llm4s/tripper/workflow/TravelPlanningWorkflow.scala`

Replace the current implementation with proper workflows4s composition:

```scala
package io.github.llm4s.tripper.workflow

import cats.effect.IO
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.logging.TripperLogger
import io.github.llm4s.tripper.mcp.MCPClientManagerLike
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import io.github.llm4s.tripper.workflow.steps.*

import scala.concurrent.duration.*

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
   * Create the complete travel planning workflow with all steps composed.
   * Uses the >>> operator for proper workflows4s composition.
   * 
   * Steps: POI Discovery >>> POI Research >>> Plan Generation >>> Accommodation Discovery >>> Plan Finalization
   * 
   * @param stepProvider Provider for step implementations (real or mock)
   * @return Composed WIO workflow with unified error handling
   */
  def createWorkflow(stepProvider: StepProvider): WIO[State, WorkflowError, State] = {
    // Compose all steps using >>> operator
    // Each step's output state becomes the next step's input state
    val composedWorkflow: WIO[State, WorkflowStepError, State] = 
      stepProvider.poiDiscoveryStep
        .mapError(e => e: WorkflowStepError) >>>
      stepProvider.poiResearchStep
        .mapError(e => e: WorkflowStepError) >>>
      stepProvider.travelPlanGenerationStep
        .mapError(e => e: WorkflowStepError) >>>
      stepProvider.accommodationDiscoveryStep
        .mapError(e => e: WorkflowStepError) >>>
      stepProvider.planFinalizationStep
        .mapError(e => e: WorkflowStepError)
    
    // Convert step errors to WorkflowError
    composedWorkflow.handleErrorWith(
      WIO.pure.makeFrom[(State, WorkflowStepError)] { case (state, stepError) =>
        state.copy(
          errors = state.errors :+ stepError.description,
          completed = false
        )
      }.done
    ).map(_.copy(completed = true))
     .mapError(e => WorkflowError.GenericWorkflowError(e.description, new RuntimeException(e.description)))
     .named("Complete Travel Planning Workflow")
  }

  /**
   * Create workflow with REAL MCP tools (DEFAULT).
   * This is the production workflow.
   */
  def createRealWorkflow(
    mcpClientManager: MCPClientManagerLike,
    llmClients: ConfiguredClients
  ): IO[WIO[State, WorkflowError, State]] = {
    TripperLogger.forWorkflow[IO].map { logger =>
      val stepProvider = StepProvider.real(mcpClientManager, llmClients, logger)
      createWorkflow(stepProvider)
    }
  }

  /**
   * Create workflow with MOCK data.
   * Used when --useMockData flag is provided.
   */
  def createMockWorkflow(llmClients: ConfiguredClients): WIO[State, WorkflowError, State] = {
    val stepProvider = StepProvider.mock(llmClients)
    createWorkflow(stepProvider)
  }

  /**
   * Execute the workflow using workflows4s runtime.
   * 
   * @param initialState Initial workflow state
   * @param workflow The WIO workflow to execute
   * @return IO containing final state or workflow error
   */
  def executeWorkflow(
    initialState: State,
    workflow: WIO[State, WorkflowError, State]
  ): IO[Either[WorkflowError, State]] = {
    import workflows4s.runtime.*
    import workflows4s.runtime.instanceengine.WorkflowInstanceEngine
    
    for {
      logger <- TripperLogger.forWorkflow[IO]
      _ <- logger.info(s"Executing workflows4s workflow: ${initialState.workflowId}")
      
      // Create sync runtime for immediate execution
      engine = WorkflowInstanceEngine.basic()
      runtime = InMemorySyncRuntime.create(
        workflow = workflow.provideInput(initialState),
        initialState = initialState,
        engine = engine,
        templateId = s"travel-planning-${initialState.workflowId}"
      )
      
      // Create and execute instance
      instance = runtime.createInstance(initialState.workflowId)
      _ = instance.wakeup()
      
      finalState = instance.queryState()
      
      _ <- logger.info(s"Workflow completed: ${finalState.workflowId}, completed: ${finalState.completed}")
      
    } yield {
      if (finalState.completed && finalState.errors.isEmpty) {
        Right(finalState)
      } else {
        Left(WorkflowError.GenericWorkflowError(
          s"Workflow completed with errors: ${finalState.errors.mkString(", ")}",
          new RuntimeException(finalState.errors.mkString("; "))
        ))
      }
    }
  }

  /**
   * Execute workflow with timeout.
   */
  def executeWithTimeout(
    initialState: State,
    workflow: WIO[State, WorkflowError, State],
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
```

---

### Step 1.6.4: Update WorkflowFactory

**File**: `src/main/scala/io/github/llm4s/tripper/workflow/WorkflowFactory.scala`

Simplify to delegate to TravelPlanningWorkflow:

```scala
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
  ): IO[WIO[State, WorkflowError, State]] = {
    TravelPlanningWorkflow.createRealWorkflow(mcpClientManager, llmClients)
  }
  
  /**
   * Create the MOCK workflow.
   * Used when --useMockData flag is provided.
   */
  def createMockWorkflow(llmClients: ConfiguredClients): WIO[State, WorkflowError, State] = {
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
```

---

### Step 1.6.5: Update CLI Integration

**File**: `src/main/scala/io/github/llm4s/tripper/cli/CLI.scala`

Update CLI to use `--useMockData` flag (inverted from previous):

```scala
@main
def plan(
  @arg(short = 'd', doc = "Destination (e.g., 'Paris, France')")
  destination: String,
  
  @arg(short = 's', doc = "Start date (YYYY-MM-DD)")
  startDate: String,
  
  @arg(short = 'e', doc = "End date (YYYY-MM-DD)")
  endDate: String,
  
  // ... other args ...
  
  @arg(doc = "Use mock data instead of real MCP tools (for development/testing)")
  useMockData: Flag = Flag(false)  // INVERTED: Default is REAL, flag enables MOCK
): Unit = {
  // ...
}

// In runPlanWorkflow:
private def runPlanWorkflow(
  // ... params ...
  useMockData: Boolean  // RENAMED from useMcpTools
): IO[Unit] = {
  for {
    // ... setup ...
    
    // Select workflow based on mode
    // DEFAULT: Real MCP tools
    // WITH --useMockData: Mock data
    workflowIO: IO[Either[WorkflowError, State]] =
      if (useMockData) {
        // Mock mode for development/testing
        for {
          llmClients <- ConfiguredClients.default
          workflow = WorkflowFactory.createMockWorkflow(llmClients)
          result <- TravelPlanningWorkflow.executeWorkflow(initialState, workflow)
        } yield result
      } else {
        // REAL mode (DEFAULT) - uses MCP tools
        ConfiguredClients.default.flatMap { llmClients =>
          MCPClientManager.defaultResource.use { mcpClientManager =>
            for {
              workflow <- WorkflowFactory.createRealWorkflow(mcpClientManager, llmClients)
              result <- TravelPlanningWorkflow.executeWorkflow(initialState, workflow)
            } yield result
          }
        }
      }
    
    // ... rest of workflow execution ...
  } yield ()
}
```

---

### Step 1.6.6: Remove Deprecated Code

Remove the following deprecated implementations:

1. **Remove from `TravelPlanningWorkflow.scala`:**
   - `executeWorkflowComposed()` - replaced by `executeWorkflow()`
   - `executeRealWorkflowStepsSequentially()` - no longer needed
   - `simulateRealPOIDiscovery()` and all other `simulate*` methods
   - `createMockWorkflow()` (the old version that returns mock data)

2. **Remove from `WorkflowFactory.scala`:**
   - `createCompleteRealWorkflow()` - the non-WIO version
   - `createRealWorkflowSteps()` - the non-WIO version

3. **Update imports** in all files to use the new WIO-based steps

---

### Step 1.6.7: Update Tests

**File**: `src/test/scala/io/github/llm4s/tripper/workflow/TravelPlanningWorkflowSpec.scala`

```scala
package io.github.llm4s.tripper.workflow

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import io.github.llm4s.tripper.workflow.steps.*
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

class TravelPlanningWorkflowSpec extends AnyFunSuite with Matchers {

  test("createWorkflow should compose all 5 steps using >>> operator") {
    // Verify the workflow is a proper WIO composition
    val mockProvider = createMockStepProvider()
    val workflow = TravelPlanningWorkflow.createWorkflow(mockProvider)
    
    workflow shouldBe a[WIO[State, WorkflowError, State]]
  }

  test("executeWorkflow should run all steps in sequence") {
    val mockProvider = createMockStepProvider()
    val workflow = TravelPlanningWorkflow.createWorkflow(mockProvider)
    val initialState = createTestInitialState()
    
    val result = TravelPlanningWorkflow.executeWorkflow(initialState, workflow).unsafeRunSync()
    
    result shouldBe a[Right[?, State]]
    result.toOption.get.completed shouldBe true
  }

  test("workflow should use real MCP tools by default") {
    // This test verifies the default behavior uses real tools
    // Requires MCP servers to be available
    pending // Enable when MCP servers are configured
  }

  test("workflow should use mock data when --useMockData is set") {
    val mockLlmClients = createMockConfiguredClients()
    val workflow = WorkflowFactory.createMockWorkflow(mockLlmClients)
    val initialState = createTestInitialState()
    
    val result = TravelPlanningWorkflow.executeWorkflow(initialState, workflow).unsafeRunSync()
    
    result shouldBe a[Right[?, State]]
  }

  // Helper methods...
}
```

---

### Success Criteria for Task 1.6 (REVISED)

| Criteria | Description | Verification |
|----------|-------------|--------------|
| **Single Workflow** | Only ONE workflows4s WIO workflow exists | No alternative workflow paths |
| **WIO Composition** | Steps composed using `>>>` operator | Check TravelPlanningWorkflow code |
| **Default is Real** | Default execution uses real MCP tools | Run without flags, verify real data |
| **Mock Flag Works** | `--useMockData` triggers mock mode | Run with flag, verify mock data |
| **All Steps Execute** | All 5 steps run in sequence via WIO | Check logs show all 5 steps |
| **State Flow** | State correctly flows through WIO steps | Assert final state has all data |
| **Error Handling** | Errors propagate through WIO chain | Test with failing step |
| **Runtime Integration** | Uses workflows4s InMemorySyncRuntime | Check runtime creation |
| **Compilation** | All code compiles without errors | `sbt compile` succeeds |
| **Tests Pass** | All unit and integration tests pass | `sbt test` succeeds |

---

### Verification Commands

```bash
# Run with REAL MCP tools (DEFAULT)
sbt "runMain io.github.llm4s.tripper.Main plan \
  -d Paris,France \
  -s 2025-06-01 \
  -e 2025-06-05 \
  -p art,history \
  -n JohnDoe \
  -i museums,architecture \
  -v \
  -o paris-real-trip.json"

# Run with MOCK data (for development/testing)
sbt "runMain io.github.llm4s.tripper.Main plan \
  -d Paris,France \
  -s 2025-06-01 \
  -e 2025-06-05 \
  -p art,history \
  -n JohnDoe \
  -i museums,architecture \
  --useMockData \
  -v \
  -o paris-mock-trip.json"
```

---

### Environment Configuration

```bash
# Required for default (real) mode
export GOOGLE_MAPS_API_KEY=your_google_maps_api_key
export BRAVE_API_KEY=your_brave_search_api_key

# LLM API Keys (choose one)
export OPENAI_API_KEY=your_openai_api_key
# OR
export ANTHROPIC_API_KEY=your_anthropic_api_key

# Optional: Force mock mode via environment
export TRIPPER_USE_MOCK_DATA=true
```

---

### Files to Create/Modify Summary

| File | Action | Description |
|------|--------|-------------|
| `steps/StepProvider.scala` | **CREATE** | Abstraction for real vs mock steps |
| `steps/RealPOIDiscoveryWIOStep.scala` | **CREATE** | WIO wrapper for real POI discovery |
| `steps/RealPOIResearchWIOStep.scala` | **CREATE** | WIO wrapper for real POI research |
| `steps/RealTravelPlanGenerationWIOStep.scala` | **CREATE** | WIO wrapper for real plan generation |
| `steps/RealAccommodationDiscoveryWIOStep.scala` | **CREATE** | WIO wrapper for real accommodation |
| `steps/RealPlanFinalizationWIOStep.scala` | **CREATE** | WIO wrapper for real finalization |
| `TravelPlanningWorkflow.scala` | **MODIFY** | Replace with proper WIO composition |
| `WorkflowFactory.scala` | **MODIFY** | Simplify to delegate to TravelPlanningWorkflow |
| `cli/CLI.scala` | **MODIFY** | Change `--useMcpTools` to `--useMockData` |
| `TravelPlanningWorkflowSpec.scala` | **MODIFY** | Update tests for new architecture |

---

## Phase 2: LLM Client Integration

### Task 2.1: LLM Configuration ✅ IMPLEMENTED

**Status**: Complete with role-based configuration

**File**: `src/main/scala/io/github/llm4s/tripper/config/TripperConfig.scala`

The actual implementation uses a more sophisticated role-based configuration:

```scala
/**
 * LLM configuration for different roles.
 */
final case class LLMConfig(
  planner: LLMModelConfig,
  researcher: LLMModelConfig
) derives ConfigReader

/**
 * Configuration for a specific LLM model.
 */
final case class LLMModelConfig(
  provider: String,
  model: String,
  temperature: Double,
  maxTokens: Int,
  timeout: FiniteDuration = 30.seconds
) derives ConfigReader
```

**Configuration File**: `src/main/resources/application.conf`

```hocon
tripper {
  llm {
    # Strategic planner - high-quality model for planning and synthesis
    planner {
      provider = "openai"
      provider = ${?LLM_PLANNER_PROVIDER}
      model = "gpt-4"
      model = ${?LLM_PLANNER_MODEL}
      temperature = 0.7
      temperature = ${?LLM_PLANNER_TEMPERATURE}
      max-tokens = 4000
      max-tokens = ${?LLM_PLANNER_MAX_TOKENS}
      timeout = 60s
      timeout = ${?LLM_PLANNER_TIMEOUT}
    }
    
    # Tactical researcher - cost-effective model for parallel research
    researcher {
      provider = "openai"
      provider = ${?LLM_RESEARCHER_PROVIDER}
      model = "gpt-4-mini"
      model = ${?LLM_RESEARCHER_MODEL}
      temperature = 0.5
      temperature = ${?LLM_RESEARCHER_TEMPERATURE}
      max-tokens = 2000
      max-tokens = ${?LLM_RESEARCHER_MAX_TOKENS}
      timeout = 30s
      timeout = ${?LLM_RESEARCHER_TIMEOUT}
    }
  }
}
```

### Task 2.2: LLM Client Implementation ✅ IMPLEMENTED

**Status**: Complete with different design than originally planned

**Files**:
- `src/main/scala/io/github/llm4s/tripper/llm/ConfiguredClients.scala`
- `src/main/scala/io/github/llm4s/tripper/llm/LLMClientFactory.scala`

The actual implementation uses llm4s native `LLMClient` directly instead of a custom wrapper:

```scala
/**
 * Container for pre-configured LLM clients and their options.
 */
final case class ConfiguredClients(
  plannerClient: LLMClient,
  researcherClient: LLMClient,
  plannerOptions: CompletionOptions,
  researcherOptions: CompletionOptions,
  plannerSystemMessage: SystemMessage,
  researcherSystemMessage: SystemMessage
)

object ConfiguredClients {
  def fromConfig(config: TripperConfig): IO[ConfiguredClients] = {
    for {
      plannerClient <- LLMClientFactory.createPlannerClient(config)
      researcherClient <- LLMClientFactory.createResearcherClient(config)
    } yield ConfiguredClients(...)
  }
}
```

**Key Differences from Original Plan**:
- Uses two role-specific clients (planner/researcher) instead of single client
- Uses llm4s native `LLMClient` directly instead of custom wrapper trait
- Persona configuration is separate from LLM model configuration
- Currently only OpenAI provider is implemented (see `docs/WISHLIST.md` for Anthropic)

### Task 2.3: Prompt Engineering ✅ IMPLEMENTED

**Status**: Complete with step-specific prompt files

**Files** (in `src/main/scala/io/github/llm4s/tripper/workflow/steps/`):
- `POIDiscoveryPrompt.scala` - Prompts for POI discovery
- `POIResearchPrompt.scala` - Prompts for POI research
- `PlanGenerationPrompt.scala` - Prompts for itinerary generation
- `AccommodationSearchPrompt.scala` - Prompts for accommodation search

**Key Difference from Original Plan**:
- Prompts are co-located with their respective steps instead of a single `Prompts.scala` file
- Each prompt file is specific to its workflow step

---

## Phase 3: Real Data Source Integration

### Task 3.1: Google Places API Integration

**Dependencies** (add to `build.sbt`):

```scala
"com.google.maps" % "google-maps-services" % "2.2.0"
```

**File**: `src/main/scala/io/github/llm4s/tripper/external/GooglePlacesClient.scala`

```scala
package io.github.llm4s.tripper.external

import cats.effect.IO
import com.google.maps.GeoApiContext
import com.google.maps.PlacesApi
import com.google.maps.model.*
import io.github.llm4s.tripper.domain.PointOfInterest

class GooglePlacesClient(apiKey: String) {
  
  private val context: GeoApiContext = new GeoApiContext.Builder()
    .apiKey(apiKey)
    .build()
  
  def searchNearby(
    location: String,
    radius: Int,
    placeType: PlaceType
  ): IO[List[PointOfInterest]] = {
    IO.blocking {
      val results = PlacesApi.nearbySearchQuery(context, new LatLng(0, 0))  // TODO: geocode location first
        .radius(radius)
        .`type`(placeType)
        .await()
      
      results.results.toList.map(convertToPointOfInterest)
    }
  }
  
  private def convertToPointOfInterest(place: PlacesSearchResult): PointOfInterest = {
    PointOfInterest(
      name = place.name,
      category = place.types.headOption.map(_.toString).getOrElse("attraction"),
      description = Option(place.vicinity),
      location = place.vicinity,
      rating = Option(place.rating).map(_.toDouble),
      estimatedDuration = 60,
      tags = place.types.map(_.toString).toList
    )
  }
}
```

---

## Phase 4: Workflow Orchestration Updates

### Task 4.1: Workflow Factory

**Note**: This section is superseded by **Task 1.6: Complete Real Workflow Integration** above, which provides the definitive implementation for `WorkflowFactory.createCompleteRealWorkflow()`.

**File**: `src/main/scala/io/github/llm4s/tripper/workflow/WorkflowFactory.scala` (modify)

```scala
import cats.effect.IO
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.logging.TripperLogger
import io.github.llm4s.tripper.mcp.MCPClientManagerLike
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext._
import io.github.llm4s.tripper.workflow.steps._
import org.typelevel.log4cats.Logger

object WorkflowFactory {
  
  /**
   * Create a complete real workflow with all MCP-integrated steps.
   * This is the production workflow used when --useMcpTools is enabled.
   *
   * @param mcpClientManager MCP client manager for all MCP tools (trait for testability)
   * @param llmClients Pre-configured LLM clients
   * @return IO containing complete workflow function
   */
  def createCompleteRealWorkflow(
    mcpClientManager: MCPClientManagerLike,
    llmClients: ConfiguredClients
  ): IO[TravelPlanningState => IO[Either[WorkflowError, TravelPlanningState]]] = {
    TripperLogger.forWorkflow[IO].map { logger =>
      createRealWorkflowSteps(mcpClientManager, llmClients, logger)
    }
  }

  private def createRealWorkflowSteps(
    mcpClientManager: MCPClientManagerLike,
    llmClients: ConfiguredClients,
    logger: Logger[IO]
  ): TravelPlanningState => IO[Either[WorkflowError, TravelPlanningState]] = { initialState =>
    
    // Chain all real steps sequentially
    val step1 = RealPOIDiscoveryStep(mcpClientManager, logger)
    val step2 = RealPOIResearchStep(llmClients, mcpClientManager, logger)
    val step3 = RealTravelPlanGenerationStep(llmClients, logger)
    val step4 = RealAccommodationDiscoveryStep(mcpClientManager, logger)
    val step5 = RealPlanFinalizationStep(llmClients, logger)

    for {
      _ <- logger.info(s"Starting complete real workflow: ${initialState.workflowId}")
      
      // Step 1: POI Discovery (MCP Google Maps)
      _ <- logger.info("Step 1/5: Real POI Discovery")
      result1 <- step1(initialState)
      state1 <- IO.fromEither(result1)
      
      // Step 2: POI Research (LLM + MCP Web Search)
      _ <- logger.info("Step 2/5: Real POI Research")
      result2 <- step2(state1)
      state2 <- IO.fromEither(result2)
      
      // Step 3: Travel Plan Generation (LLM)
      _ <- logger.info("Step 3/5: Real Travel Plan Generation")
      result3 <- step3(state2)
      state3 <- IO.fromEither(result3)
      
      // Step 4: Accommodation Discovery (MCP OpenBnB)
      _ <- logger.info("Step 4/5: Real Accommodation Discovery")
      result4 <- step4(state3)
      state4 <- IO.fromEither(result4)
      
      // Step 5: Plan Finalization (LLM)
      _ <- logger.info("Step 5/5: Real Plan Finalization")
      result5 <- step5(state4)
      finalState <- IO.fromEither(result5)
      
      _ <- logger.info(s"Complete real workflow finished: ${finalState.workflowId}")
      
    } yield Right(finalState)
  }.handleErrorWith { error =>
    IO.pure(Left(WorkflowError.GenericWorkflowError(
      s"Real workflow failed: ${error.getMessage}",
      error
    )))
  }
  
  /**
   * Create simulated workflow for development/testing.
   */
  def createSimulatedWorkflow(): TravelPlanningState => IO[Either[WorkflowError, TravelPlanningState]] = {
    TravelPlanningWorkflow.executeWorkflowComposed(_)
  }
}
```

### Task 4.2: CLI Integration

**Note**: This section is superseded by **Step 1.6.2: Update CLI Integration** above.

**File**: `src/main/scala/io/github/llm4s/tripper/cli/CLI.scala` (modify)

```scala
private def runPlanWorkflow(
  // ... parameters
  useMcpTools: Boolean
): IO[Unit] = {
  for {
    logger <- TripperLogger.forWorkflow[IO]
    
    _ <- if (verbose) logger.info(s"Using ${if (useMcpTools) "real" else "simulated"} workflow") else IO.unit
    
    // Select workflow IO (real MCP-backed workflow vs simulated workflow)
    workflowIO: IO[Either[WorkflowError, State]] =
      if (useMcpTools) {
        // Use complete real workflow with all MCP steps
        for {
          llmClients <- ConfiguredClients.fromConfig
          result <- MCPClientManager.defaultResource.use { mcpClientManager =>
            for {
              realWorkflow <- WorkflowFactory.createCompleteRealWorkflow(mcpClientManager, llmClients)
              result <- realWorkflow(initialState)
            } yield result
          }
        } yield result
      } else {
        // Use simulated workflow for development/testing
        TravelPlanningWorkflow.executeWorkflowComposed(initialState)
      }
    
    result <- workflowIO
    
    // ... rest of implementation
  } yield ()
}
```

### Task 4.3: Main Entry Point Update

**File**: `src/main/scala/io/github/llm4s/tripper/Main.scala` (modify)

The Main entry point validates MCP environment when `--useMcpTools` is provided:

```scala
object Main extends IOApp.Simple {
  
  /**
   * Validate MCP environment for commands that use --useMcpTools.
   * Returns true if validation passes or command doesn't use MCP tools.
   */
  private def validateMcpEnvironment(args: List[String]): IO[Boolean] = {
    IO.delay {
      val useMcpTools = args.contains("--useMcpTools")
      
      if (useMcpTools) {
        val env = sys.env.get("TRIPPER_ENV").getOrElse("development")
        val useRealMCP = sys.env.get("USE_REAL_MCP").contains("true")
        
        if (!useRealMCP && env != "production") {
          System.err.println("❌ Error: Real MCP workflow requires environment configuration:")
          System.err.println("   Set USE_REAL_MCP=true to enable real MCP tools")
          System.err.println("   Or set TRIPPER_ENV=production for production MCP configuration")
          System.err.println("   Otherwise, run without --useMcpTools to use simulated workflow")
          false
        } else {
          true
        }
      } else {
        true
      }
    }
  }
  
  override def run: IO[Unit] = {
    for {
      valid <- validateMcpEnvironment(args.toList)
      _ <- if (valid) CLI.run(args) else IO.unit
    } yield ()
  }
}
```

---

## Configuration Reference

### Complete `application.conf`

```hocon
# LLM Configuration
llm {
  provider = "openai"
  provider = ${?LLM_PROVIDER}
  
  api-key = ""
  api-key = ${?OPENAI_API_KEY}
  
  model = "gpt-4"
  model = ${?LLM_MODEL}
  
  temperature = 0.7
  max-tokens = 2000
  timeout = 30
}

# MCP Configuration (stdio-based, no gateway needed)
mcp {
  # Timeout for MCP server responses
  timeout = 30s
  
  # Servers to enable (comma-separated)
  enabled-servers = "google-maps,brave-search,wikipedia,airbnb"
  enabled-servers = ${?MCP_ENABLED_SERVERS}
}

# Google Places Configuration (for direct API access if needed)
google {
  places-api-key = ""
  places-api-key = ${?GOOGLE_PLACES_API_KEY}
}

# Caching Configuration
cache {
  enabled = true
  ttl-seconds = 3600  # 1 hour
  max-size = 1000
}
```

### Environment Variables

Create `.env` file (DO NOT COMMIT):

```bash
# MCP Server API Keys (passed to Docker containers)
GOOGLE_MAPS_API_KEY=AIza...
BRAVE_API_KEY=BSA...
GITHUB_PERSONAL_ACCESS_TOKEN=ghp_...

# LLM Provider
OPENAI_API_KEY=sk-...
LLM_MODEL=gpt-4
LLM_PROVIDER=openai

# Feature Flags
USE_REAL_MCP=true
TRIPPER_ENV=production

# Optional: Specify which MCP servers to enable
MCP_ENABLED_SERVERS=google-maps,brave-search,wikipedia,airbnb
```

### Docker Requirements

The stdio-based MCP architecture requires Docker to be installed and running:

```bash
# Verify Docker is available
docker --version

# Pull required MCP server images
docker pull mcp/google-maps
docker pull mcp/brave-search
docker pull mcp/wikipedia-mcp
docker pull mcp/openbnb-airbnb
docker pull mcp/puppeteer
docker pull mcp/fetch
```

---

## Testing Strategy

### Unit Tests

Test each component in isolation using mock implementations of `MCPClientManagerLike` and `MCPClientLike`:

```scala
class RealPOIDiscoveryStepSpec extends AnyFreeSpec with Matchers {
  
  // Create mock MCP client for testing
  class MockMCPClient(toolResult: Either[Throwable, ujson.Value]) extends MCPClientLike {
    override def getTools(): Seq[ToolFunction[?, ?]] = Seq(mockSearchTool)
    override def close(): Unit = {}
  }
  
  class MockMCPClientManager(mockClient: Option[MCPClientLike]) extends MCPClientManagerLike {
    override def getClient(serverName: String): Option[MCPClientLike] = 
      if (serverName == "google-maps") mockClient else None
    override def getAllTools: List[ToolFunction[?, ?]] = mockClient.toList.flatMap(_.getTools())
    override def getToolsFromServer(serverName: String): Option[Seq[ToolFunction[?, ?]]] = 
      mockClient.map(_.getTools())
    override def closeAll(): Unit = {}
  }
  
  "RealPOIDiscoveryStep" - {
    "should parse MCP results correctly" in { ... }
    "should rank POIs by relevance" in { ... }
    "should handle API failures gracefully" in { ... }
    "should use fallback when MCP client unavailable" in { ... }
  }
}
```

### Integration Tests

Test with real APIs (use test credentials):

```scala
class RealWorkflowIntegrationSpec extends AnyFreeSpec with Matchers {
  "Complete real workflow" - {
    "should generate real travel plan end-to-end" in {
      // This will make real API calls - use sparingly
      val result = MCPClientManager.defaultResource.use { mcpClientManager =>
        for {
          llmClients <- ConfiguredClients.fromConfig
          workflow <- WorkflowFactory.createCompleteRealWorkflow(mcpClientManager, llmClients)
          result <- workflow(initialState)
        } yield result
      }.unsafeRunSync()
      
      result shouldBe a[Right[_, _]]
      result.toOption.get.itineraryIdeas shouldBe defined
      result.toOption.get.finalPlan shouldBe defined
    }
  }
}
```

### Performance Tests

Measure workflow execution time:

```scala
class WorkflowPerformanceSpec extends AnyFunSuite {
  test("should complete workflow in under 60 seconds") {
    val start = System.currentTimeMillis()
    val result = runWorkflow()
    val duration = System.currentTimeMillis() - start
    assert(duration < 60000)
  }
}
```

---

## Deployment Checklist

### Pre-Deployment

- [ ] All tests passing
- [ ] API credentials configured
- [ ] Rate limiting implemented
- [ ] Error handling tested
- [ ] Logging configured
- [ ] Metrics collection enabled
- [ ] Cost monitoring in place

### Deployment

- [ ] Build Docker image
- [ ] Deploy to staging
- [ ] Run smoke tests
- [ ] Monitor for errors
- [ ] Deploy to production
- [ ] Monitor metrics

### Post-Deployment

- [ ] Verify API costs
- [ ] Check error rates
- [ ] Review performance metrics
- [ ] Collect user feedback
- [ ] Iterate and improve

---

## Cost Optimization

### Strategies

1. **Caching**: Cache POI searches, LLM responses
2. **Rate Limiting**: Prevent excessive API calls
3. **Batch Processing**: Group similar requests
4. **Model Selection**: Use cheaper models where appropriate
5. **Prompt Optimization**: Reduce token usage

### Cost Estimates

Per trip plan (approximate):

- **LLM Calls**: $0.10 - $0.30
  - POI Research: $0.05
  - Itinerary Generation: $0.10
  - Plan Finalization: $0.05
  
- **Google Places API**: $0.05 - $0.10
  - POI Search: $0.05
  - Place Details: $0.05
  
- **Total**: $0.15 - $0.40 per plan

With caching: $0.05 - $0.15 per plan

---

## Monitoring & Observability

### Key Metrics

1. **Performance**:
   - Workflow execution time
   - API response times
   - Cache hit rate

2. **Quality**:
   - POI relevance score
   - Itinerary completeness
   - User satisfaction

3. **Cost**:
   - API calls per plan
   - Cost per plan
   - Monthly spend

4. **Reliability**:
   - Error rate
   - API availability
   - Fallback usage

### Logging

Use structured logging:

```scala
logger.info(
  "workflow_completed",
  "workflow_id" -> workflowId,
  "destination" -> destination,
  "duration_ms" -> duration,
  "poi_count" -> poiCount,
  "cost_usd" -> cost
)
```

---

## Troubleshooting Guide

### Common Issues

**Issue**: Docker container fails to start  
**Solution**: Ensure Docker is running and the MCP server image is pulled. Check `docker logs` for errors.

**Issue**: MCP server initialization timeout  
**Solution**: Increase timeout in MCPServerConfig. Some servers take longer to initialize.

**Issue**: "Tool not found" error  
**Solution**: List available tools from the MCP server using `client.getTools()` and verify the tool name.

**Issue**: API rate limit exceeded  
**Solution**: Implement exponential backoff, use caching, reduce concurrent requests.

**Issue**: LLM responses not parsing correctly  
**Solution**: Improve prompts, add response validation, check JSON format.

**Issue**: Workflow timeout  
**Solution**: Optimize API calls, increase timeout, add parallelization.

**Issue**: High costs  
**Solution**: Enable caching, use cheaper models, optimize prompts.

**Issue**: Docker permission denied  
**Solution**: Add user to docker group: `sudo usermod -aG docker $USER`

**Issue**: Environment variables not passed to Docker  
**Solution**: Verify `.env` file is loaded and variables are exported before running.

### Debugging MCP Connections

```bash
# Test MCP server directly
echo '{"jsonrpc":"2.0","id":"1","method":"initialize","params":{"protocolVersion":"2024-11-05","capabilities":{}}}' | \
  docker run -i --rm -e GOOGLE_MAPS_API_KEY=$GOOGLE_MAPS_API_KEY mcp/google-maps

# List available tools
echo '{"jsonrpc":"2.0","id":"2","method":"tools/list","params":{}}' | \
  docker run -i --rm mcp/wikipedia-mcp

# Check Docker container logs
docker logs <container_id>
```

---

## Implementation Status

### Completed Tasks ✅

| Task | Status | Description |
|------|--------|-------------|
| **Task 0.1: MCP Architecture Migration** | ✅ Complete | Native llm4s MCP client with stdio transport |
| **Task 1.1: RealPOIDiscoveryStep** | ✅ Complete | Uses `MCPClientManagerLike`, Google Maps MCP |
| **Task 1.2: RealPOIResearchStep** | ✅ Complete | Uses `ConfiguredClients` + MCP tools |
| **Task 1.3: RealTravelPlanGenerationStep** | ✅ Complete | LLM-based itinerary generation |
| **Task 1.4: RealAccommodationDiscoveryStep** | ✅ Complete | Uses OpenBnB/Airbnb MCP server |
| **Task 1.5: RealPlanFinalizationStep** | ✅ Complete | LLM-based finalization with tips |
| **Task 1.6: Complete Real Workflow Integration** | ✅ Complete | WIO composition with `>>>` operator |

### Files Created/Modified

| File | Status | Description |
|------|--------|-------------|
| `steps/StepProvider.scala` | ✅ Created | Abstraction for real vs mock steps |
| `steps/RealPOIDiscoveryWIOStep.scala` | ✅ Created | WIO wrapper for real POI discovery |
| `steps/RealPOIResearchWIOStep.scala` | ✅ Created | WIO wrapper for real POI research |
| `steps/RealTravelPlanGenerationWIOStep.scala` | ✅ Created | WIO wrapper for real plan generation |
| `steps/RealAccommodationDiscoveryWIOStep.scala` | ✅ Created | WIO wrapper for real accommodation |
| `steps/RealPlanFinalizationWIOStep.scala` | ✅ Created | WIO wrapper for real finalization |
| `TravelPlanningWorkflow.scala` | ✅ Modified | Proper WIO composition with `>>>` |
| `WorkflowFactory.scala` | ✅ Modified | Delegates to TravelPlanningWorkflow |
| `cli/CLI.scala` | ✅ Modified | Uses `--useMockData` flag (inverted) |

### Current Architecture

```
TravelPlanningWorkflow.createWorkflow(stepProvider)
  │
  ├── stepProvider.poiDiscoveryStep >>>
  ├── stepProvider.poiResearchStep >>>
  ├── stepProvider.travelPlanGenerationStep >>>
  ├── stepProvider.accommodationDiscoveryStep >>>
  └── stepProvider.planFinalizationStep
  │
  └── .handleErrorWith(handleStepError)  // Converts errors to state
      .map(state => state.copy(completed = true))
```

**Key Design Decisions:**
- Error type is `Nothing` after `handleErrorWith` (errors recorded in state)
- Uses `InMemorySyncRuntime` for workflow execution
- Default mode is REAL MCP tools; `--useMockData` enables mock mode

---

## Remaining Steps for Production Readiness

### Phase 2: Production Hardening (Priority: HIGH)

#### Task 2.1: End-to-End Testing with Real MCP Servers
**Status**: 🔴 Not Started  
**Complexity**: Medium | **Time**: 2-3 days

- [ ] Set up Docker environment with all MCP servers
- [ ] Create integration test suite that runs against real MCP servers
- [ ] Verify Google Maps MCP returns valid POI data
- [ ] Verify Brave Search MCP returns research results
- [ ] Verify Airbnb MCP returns accommodation listings
- [ ] Test error handling when MCP servers are unavailable
- [ ] Document required API keys and environment setup

#### Task 2.2: Error Recovery and Resilience
**Status**: 🔴 Not Started  
**Complexity**: Medium | **Time**: 2 days

- [ ] Add retry logic for transient MCP failures
- [ ] Implement circuit breaker pattern for MCP connections
- [ ] Add graceful degradation (fallback to mock data on MCP failure)
- [ ] Add timeout handling for slow MCP responses
- [ ] Improve error messages for user-facing errors

#### Task 2.3: Logging and Observability
**Status**: 🟡 Partial  
**Complexity**: Low | **Time**: 1 day

- [x] Basic logging with TripperLogger
- [ ] Add structured logging with correlation IDs
- [ ] Add metrics collection (step durations, success rates)
- [ ] Add tracing for workflow execution
- [ ] Create dashboard for monitoring

### Phase 3: User Experience (Priority: MEDIUM)

#### Task 3.1: Output Formatting
**Status**: 🟡 Partial  
**Complexity**: Low | **Time**: 1 day

- [x] JSON output format
- [ ] HTML output with styled itinerary
- [ ] PDF export capability
- [ ] Interactive web UI for results

#### Task 3.2: Input Validation
**Status**: 🟡 Partial  
**Complexity**: Low | **Time**: 1 day

- [x] Basic CLI argument validation
- [ ] Date range validation (start < end, not in past)
- [ ] Destination validation (geocoding check)
- [ ] Traveler preferences validation

### Phase 4: Performance Optimization (Priority: LOW)

#### Task 4.1: Caching
**Status**: 🔴 Not Started  
**Complexity**: Medium | **Time**: 2 days

- [ ] Cache POI discovery results by destination
- [ ] Cache research results by POI name
- [ ] Add TTL-based cache invalidation
- [ ] Consider Redis for distributed caching

#### Task 4.2: Parallel Execution
**Status**: 🔴 Not Started  
**Complexity**: High | **Time**: 3 days

- [ ] Parallelize POI research (multiple POIs simultaneously)
- [ ] Parallelize accommodation search
- [ ] Add concurrency limits to avoid rate limiting

### Phase 5: Deployment (Priority: MEDIUM)

#### Task 5.1: Containerization
**Status**: 🔴 Not Started  
**Complexity**: Medium | **Time**: 1-2 days

- [ ] Create Dockerfile for the application
- [ ] Create docker-compose.yml with all MCP servers
- [ ] Document deployment process
- [ ] Add health check endpoints

#### Task 5.2: Configuration Management
**Status**: 🟡 Partial  
**Complexity**: Low | **Time**: 1 day

- [x] Environment variable support for API keys
- [ ] Add configuration file support (application.conf)
- [ ] Add secrets management (Vault, AWS Secrets Manager)
- [ ] Document all configuration options

---

## Verification Commands

### Run with REAL MCP tools (DEFAULT)

```bash
# Set required environment variables
export GOOGLE_MAPS_API_KEY=your_google_maps_api_key
export BRAVE_API_KEY=your_brave_search_api_key
export OPENAI_API_KEY=your_openai_api_key

# Run the workflow
sbt "runMain io.github.llm4s.tripper.Main plan \
  -d Paris,France \
  -s 2025-06-01 \
  -e 2025-06-05 \
  -p art,history \
  -n JohnDoe \
  -i museums,architecture \
  -v \
  -o paris-real-trip.json"
```

### Run with MOCK data (for development/testing)

```bash
sbt "runMain io.github.llm4s.tripper.Main plan \
  -d Paris,France \
  -s 2025-06-01 \
  -e 2025-06-05 \
  -p art,history \
  -n JohnDoe \
  -i museums,architecture \
  --useMockData \
  -v \
  -o paris-mock-trip.json"
```

### Run Tests

```bash
# All tests
sbt test

# Specific test class
sbt "testOnly io.github.llm4s.tripper.workflow.TravelPlanningWorkflowTest"
```

---

## Production Readiness Checklist

| Category | Item | Status |
|----------|------|--------|
| **Core Functionality** | | |
| | All 5 workflow steps implemented | ✅ |
| | WIO composition with `>>>` operator | ✅ |
| | Error handling with state recording | ✅ |
| | Mock mode for development | ✅ |
| **Testing** | | |
| | Unit tests pass (329 tests) | ✅ |
| | Integration tests with real MCP | 🔴 |
| | End-to-end workflow test | 🔴 |
| **Reliability** | | |
| | Retry logic for transient failures | 🔴 |
| | Circuit breaker for MCP connections | 🔴 |
| | Graceful degradation | 🔴 |
| **Observability** | | |
| | Structured logging | 🟡 |
| | Metrics collection | 🔴 |
| | Distributed tracing | 🔴 |
| **Deployment** | | |
| | Dockerfile | 🔴 |
| | docker-compose.yml | 🔴 |
| | Configuration management | 🟡 |
| | Secrets management | 🔴 |

**Legend**: ✅ Complete | 🟡 Partial | 🔴 Not Started

---

## Conclusion

This implementation guide documents the technical foundation for the llm4s-tripper real trip planning application using **llm4s's native MCP client with stdio transport**.

### Current State (Task 1.6 Complete)

The core workflow implementation is **complete**:

- ✅ All 5 workflow steps implemented (POI Discovery, Research, Plan Generation, Accommodation, Finalization)
- ✅ WIO composition using `>>>` operator with proper error handling
- ✅ `StepProvider` abstraction for real vs mock step implementations
- ✅ `InMemorySyncRuntime` integration for workflow execution
- ✅ CLI with `--useMockData` flag (default is real MCP tools)
- ✅ 329 unit tests passing

### Key Architecture

```
CLI (--useMockData flag)
  │
  ├── Real Mode (default): StepProvider.real() → Real*WIOStep → MCP servers
  └── Mock Mode: StepProvider.mock() → *Step → Simulated data
  │
  └── TravelPlanningWorkflow.createWorkflow(stepProvider)
        │
        └── step1 >>> step2 >>> step3 >>> step4 >>> step5
              │
              └── .handleErrorWith(handleStepError)
```

### Remaining Work for Production

**High Priority:**
1. End-to-end testing with real MCP servers
2. Error recovery and resilience (retry, circuit breaker)
3. Structured logging with correlation IDs

**Medium Priority:**
4. Containerization (Dockerfile, docker-compose)
5. Configuration management
6. Output formatting (HTML, PDF)

**Low Priority:**
7. Caching for performance
8. Parallel execution for POI research

### Comparison with Embabel Tripper

| Aspect | Embabel Tripper | llm4s-tripper |
|--------|-----------------|---------------|
| MCP Transport | stdio | stdio |
| Server Launch | `docker run -i --rm` | `docker run -i --rm` |
| Client Library | Spring AI MCP | llm4s native MCP |
| Workflow Engine | Embabel Agent | workflows4s WIO |
| Gateway | Not needed | Not needed |

The llm4s-tripper now has feature parity with Embabel tripper for the core workflow, with the added benefit of workflows4s for workflow orchestration and Cats Effect for functional programming.
