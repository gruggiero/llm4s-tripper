# ADR-006: MCP Server Integration

**Status**: Proposed

## Question

Does llm4s integrate with MCP servers, or do you need custom integration?

## Context

Model Context Protocol (MCP) provides standardized tool integration for LLMs. Tripper uses MCP for:
- **Web search** (Brave API)
- **Wikipedia** lookups
- **Google Maps** (distance, routing, location data)
- **Puppeteer** (browser automation)
- **Airbnb** (accommodation search)
- **Image search**

MCP benefits:
- Standardized tool discovery and invocation
- Sandboxed execution (Docker containers)
- Secrets management
- Tool composition

We need to determine:
1. Does llm4s have built-in MCP support?
2. Do we need custom integration?
3. How to handle tool permissions and security?
4. Tool invocation patterns in functional Scala

## Decision

llm4s **does NOT have built-in MCP support**. However, llm4s has a **comprehensive tool system** (`ToolFunction`, `ToolRegistry`) that we can use to build a **custom MCP integration layer**.

### Architecture

```
MCP Server (Docker) <--HTTP/JSON-RPC--> MCP Client (Scala)
                                            ↓
                                    MCPToolAdapter (Bridge)
                                            ↓
                              llm4s ToolFunction (Tool System)
                                            ↓
                                    ToolRegistry (Execution)
                                            ↓
                              CompletionOptions(tools=...)
                                            ↓
                                    LLM (Tool Calling)
```

### Solution: MCP Client + llm4s Tool Adapter

Build a custom integration that:
1. **MCP Client**: HTTP client to communicate with MCP servers
2. **Tool Discovery**: Fetch available tools from MCP servers on startup
3. **Tool Adapter**: Convert MCP tool definitions to llm4s `ToolFunction`
4. **Execution Bridge**: Route llm4s tool calls to MCP server
5. **Cats Effect Integration**: Async operations with IO

### Implementation

#### 1. MCP Client (HTTP Communication)

```scala
package io.github.llm4s.tripper.mcp

import cats.effect.IO
import org.http4s._
import org.http4s.client.Client
import org.http4s.circe._
import io.circe.generic.auto._
import io.circe.syntax._

/**
 * MCP tool definition from server.
 */
case class MCPTool(
  name: String,
  description: String,
  inputSchema: ujson.Value  // JSON Schema for parameters
)

/**
 * MCP tool invocation request.
 */
case class MCPToolInvocation(
  name: String,
  arguments: ujson.Value
)

/**
 * MCP tool result.
 */
case class MCPToolResult(
  content: List[MCPContent]
)

case class MCPContent(
  `type`: String,  // "text", "image", "resource"
  text: Option[String] = None,
  data: Option[String] = None,
  mimeType: Option[String] = None
)

/**
 * Client for communicating with MCP servers via HTTP.
 */
class MCPClient(httpClient: Client[IO], baseUrl: String) {
  
  /**
   * List available tools from MCP server.
   */
  def listTools: IO[List[MCPTool]] = {
    val request = Request[IO](
      method = Method.POST,
      uri = Uri.unsafeFromString(s"$baseUrl/tools/list")
    ).withEntity(ujson.Obj().render())
    
    httpClient.expect[String](request).map { response =>
      val json = ujson.read(response)
      json("tools").arr.map { toolJson =>
        MCPTool(
          name = toolJson("name").str,
          description = toolJson("description").str,
          inputSchema = toolJson("inputSchema")
        )
      }.toList
    }
  }
  
  /**
   * Invoke an MCP tool.
   */
  def invokeTool(name: String, arguments: ujson.Value): IO[MCPToolResult] = {
    val request = Request[IO](
      method = Method.POST,
      uri = Uri.unsafeFromString(s"$baseUrl/tools/call")
    ).withEntity(
      ujson.Obj(
        "name" -> name,
        "arguments" -> arguments
      ).render()
    )
    
    httpClient.expect[String](request).map { response =>
      val json = ujson.read(response)
      MCPToolResult(
        content = json("content").arr.map { contentJson =>
          MCPContent(
            `type` = contentJson("type").str,
            text = contentJson.obj.get("text").map(_.str),
            data = contentJson.obj.get("data").map(_.str),
            mimeType = contentJson.obj.get("mimeType").map(_.str)
          )
        }.toList
      )
    }
  }
}

object MCPClient {
  /**
   * Create MCP client for specific server.
   */
  def create(httpClient: Client[IO], host: String = "localhost", port: Int = 9011): MCPClient = {
    new MCPClient(httpClient, s"http://$host:$port")
  }
}
```

#### 2. MCP Tool Adapter (Bridge to llm4s)

```scala
package io.github.llm4s.tripper.mcp

import cats.effect.IO
import org.llm4s.toolapi._
import upickle.default._

/**
 * Adapter that converts MCP tools to llm4s ToolFunction.
 */
object MCPToolAdapter {
  
  /**
   * Convert MCP tool to llm4s ToolFunction.
   */
  def adaptTool(mcpTool: MCPTool, mcpClient: MCPClient): ToolFunction[Map[String, Any], MCPToolResponse] = {
    // Convert MCP JSON Schema to llm4s Schema
    val schema: SchemaDefinition[Map[String, Any]] = convertSchema(mcpTool.inputSchema)
    
    // Create handler that calls MCP server
    val handler: SafeParameterExtractor => Either[String, MCPToolResponse] = { params =>
      // Execute MCP call synchronously (wrapped in IO)
      val result: IO[Either[String, MCPToolResponse]] = mcpClient
        .invokeTool(mcpTool.name, params.params)
        .map { mcpResult =>
          Right(MCPToolResponse(
            content = mcpResult.content.flatMap(_.text).mkString("\n"),
            rawContent = mcpResult.content
          ))
        }
        .handleErrorWith { error =>
          IO.pure(Left(s"MCP tool execution failed: ${error.getMessage}"))
        }
      
      // Run IO synchronously (note: this blocks, see alternative below)
      result.unsafeRunSync()
    }
    
    // Build llm4s ToolFunction
    ToolBuilder[Map[String, Any], MCPToolResponse](
      name = mcpTool.name,
      description = mcpTool.description,
      schema = schema
    ).withHandler(handler).build()
  }
  
  /**
   * Convert MCP JSON Schema to llm4s SchemaDefinition.
   */
  private def convertSchema(mcpSchema: ujson.Value): SchemaDefinition[Map[String, Any]] = {
    val schemaType: String = mcpSchema.obj.get("type").map(_.str).getOrElse("object")
    
    schemaType match {
      case "object" =>
        val properties: Map[String, ujson.Value] = 
          mcpSchema.obj.get("properties")
            .map(_.obj.toMap)
            .getOrElse(Map.empty)
        
        val required: Set[String] = 
          mcpSchema.obj.get("required")
            .map(_.arr.map(_.str).toSet)
            .getOrElse(Set.empty)
        
        // Build object schema with properties
        val baseSchema = Schema.`object`[Map[String, Any]](
          mcpSchema.obj.get("description").map(_.str).getOrElse("Tool parameters")
        )
        
        // Add properties
        properties.foldLeft(baseSchema) { case (schema, (propName, propSchema)) =>
          schema.withProperty(
            Schema.property(
              propName,
              convertPropertySchema(propSchema),
              required = required.contains(propName)
            )
          )
        }
      
      case _ => 
        // Fallback to generic object schema
        Schema.`object`[Map[String, Any]]("Tool parameters")
    }
  }
  
  private def convertPropertySchema(propSchema: ujson.Value): SchemaDefinition[_] = {
    val propType: String = propSchema.obj.get("type").map(_.str).getOrElse("string")
    val description: String = propSchema.obj.get("description").map(_.str).getOrElse("")
    
    propType match {
      case "string" => 
        val base: StringSchema = Schema.string(description)
        propSchema.obj.get("enum") match {
          case Some(enumValues) => base.withEnum(enumValues.arr.map(_.str).toSeq)
          case None => base
        }
      
      case "integer" => Schema.integer(description)
      case "number" => Schema.number(description)
      case "boolean" => Schema.boolean(description)
      case "array" => 
        val itemSchema: SchemaDefinition[_] = propSchema.obj.get("items")
          .map(convertPropertySchema)
          .getOrElse(Schema.string("Item"))
        Schema.array(description, itemSchema)
      
      case _ => Schema.string(description)
    }
  }
}

/**
 * Response from MCP tool execution.
 */
case class MCPToolResponse(
  content: String,
  rawContent: List[MCPContent]
)

object MCPToolResponse {
  implicit val rw: ReadWriter[MCPToolResponse] = macroRW
}
```

#### 3. MCP Tool Registry

```scala
package io.github.llm4s.tripper.mcp

import cats.effect.IO
import org.llm4s.toolapi.{ToolFunction, ToolRegistry}
import org.http4s.client.Client

/**
 * Registry for MCP tools integrated with llm4s.
 */
class MCPToolRegistry(httpClient: Client[IO], mcpConfig: MCPConfig) {
  
  private val mcpClient: MCPClient = MCPClient.create(
    httpClient,
    mcpConfig.host,
    mcpConfig.port
  )
  
  /**
   * Discover and load all tools from MCP server.
   */
  def loadTools: IO[ToolRegistry] = {
    mcpClient.listTools.map { mcpTools =>
      // Convert each MCP tool to llm4s ToolFunction
      val llm4sTools: Seq[ToolFunction[_, _]] = mcpTools.map { mcpTool =>
        MCPToolAdapter.adaptTool(mcpTool, mcpClient)
      }
      
      // Create llm4s ToolRegistry
      new ToolRegistry(llm4sTools)
    }
  }
  
  /**
   * Load specific tools by name.
   */
  def loadToolsByName(names: Set[String]): IO[ToolRegistry] = {
    mcpClient.listTools.map { mcpTools =>
      val filtered: List[MCPTool] = mcpTools.filter(tool => names.contains(tool.name))
      val llm4sTools: Seq[ToolFunction[_, _]] = filtered.map { mcpTool =>
        MCPToolAdapter.adaptTool(mcpTool, mcpClient)
      }
      new ToolRegistry(llm4sTools)
    }
  }
}

/**
 * Configuration for MCP server connection.
 */
case class MCPConfig(
  host: String = "localhost",
  port: Int = 9011,
  enabledTools: Set[String] = Set.empty  // Empty = all tools
)
```

#### 4. Integration with Workflows

```scala
package io.github.llm4s.tripper.workflow

import cats.effect.IO
import workflows4s.wio.WIO
import org.llm4s.llmconnect.LLMClient
import org.llm4s.llmconnect.model._
import org.llm4s.toolapi.{ToolRegistry, ToolCallRequest, ToolMessage}
import io.github.llm4s.tripper.mcp.{MCPToolRegistry, MCPConfig}

object TravelPlanningWithMCP {
  
  /**
   * Create workflow with MCP tools.
   */
  def createWithMCP(
    client: LLMClient,
    mcpConfig: MCPConfig,
    httpClient: org.http4s.client.Client[IO]
  ): IO[WIO.Initial] = {
    // Load MCP tools on startup
    val mcpRegistry: MCPToolRegistry = new MCPToolRegistry(httpClient, mcpConfig)
    
    mcpRegistry.loadToolsByName(Set(
      "brave_web_search",
      "fetch",
      "wikipedia",
      "google_maps"
    )).map { toolRegistry =>
      buildWorkflow(client, toolRegistry)
    }
  }
  
  private def buildWorkflow(
    client: LLMClient,
    toolRegistry: ToolRegistry
  ): WIO.Initial = {
    
    // Research POIs with MCP tools
    val researchWithTools: WIO[State, Nothing, State] = WIO
      .runIO[State] { state =>
        for {
          // Build conversation
          conversation <- IO.pure(
            Conversation(Seq(
              SystemMessage("You are a travel researcher. Use available tools to research locations."),
              UserMessage(s"Research: ${state.pointsOfInterest.head.name}")
            ))
          )
          
          // Call LLM with MCP tools
          options = CompletionOptions(tools = toolRegistry.tools)
          
          result <- IO.delay(client.complete(conversation, options))
          
          // Process tool calls
          processedResult <- result match {
            case Right(completion) if completion.message.toolCalls.nonEmpty =>
              // Execute tools
              val toolMessages: List[ToolMessage] = completion.message.toolCalls.map { tc =>
                val request: ToolCallRequest = ToolCallRequest(tc.name, tc.arguments)
                val result: Either[_, ujson.Value] = toolRegistry.execute(request)
                
                val content: String = result match {
                  case Right(json) => json.render()
                  case Left(error) => s"""{"error": "$error"}"""
                }
                
                ToolMessage(tc.id, content)
              }.toList
              
              // Send tool results back to LLM
              val updatedConv: Conversation = conversation
                .addMessage(completion.message)
                .addMessages(toolMessages)
              
              IO.delay(client.complete(updatedConv))
            
            case other => IO.pure(other)
          }
        } yield processedResult match {
          case Right(completion) => POIResearched(completion.message.content)
          case Left(error) => POIResearchError(error.message)
        }
      }
      .handleEvent { (state, event) =>
        event match {
          case POIResearched(research) => 
            state.copy(researchedPOIs = state.researchedPOIs :+ research)
          case POIResearchError(msg) => 
            state.copy(error = Some(msg))
        }
      }
      .named("Research POI with MCP Tools")
    
    researchWithTools
  }
}
```

#### 5. Configuration

Add MCP configuration to `application.conf`:

```hocon
tripper {
  # ... existing config ...
  
  # MCP Configuration
  mcp {
    enabled = true
    host = "localhost"
    port = 9011
    
    # Tools to enable
    enabled-tools = [
      "brave_web_search",
      "fetch",
      "wikipedia", 
      "google_maps",
      "tavily_search"
    ]
    
    # Tool-specific configuration
    tools {
      brave_web_search {
        max-results = 5
      }
      google_maps {
        api-key = ${?GOOGLE_MAPS_API_KEY}
      }
    }
  }
}
```

### Alternative: Async Tool Execution

For non-blocking MCP tool execution:

```scala
/**
 * Async MCP tool adapter using Cats Effect IO.
 */
object AsyncMCPToolAdapter {
  
  /**
   * Create async tool function that returns IO.
   */
  def adaptToolAsync(
    mcpTool: MCPTool,
    mcpClient: MCPClient
  ): AsyncToolFunction[Map[String, Any], MCPToolResponse] = {
    
    val schema: SchemaDefinition[Map[String, Any]] = convertSchema(mcpTool.inputSchema)
    
    // Handler returns IO instead of blocking
    val asyncHandler: SafeParameterExtractor => IO[Either[String, MCPToolResponse]] = { params =>
      mcpClient
        .invokeTool(mcpTool.name, params.params)
        .map { mcpResult =>
          Right(MCPToolResponse(
            content = mcpResult.content.flatMap(_.text).mkString("\n"),
            rawContent = mcpResult.content
          ))
        }
        .handleErrorWith { error =>
          IO.pure(Left(s"MCP tool execution failed: ${error.getMessage}"))
        }
    }
    
    AsyncToolFunction(
      name = mcpTool.name,
      description = mcpTool.description,
      schema = schema,
      asyncHandler = asyncHandler
    )
  }
}

/**
 * Async tool function wrapper.
 */
case class AsyncToolFunction[T, R: ReadWriter](
  name: String,
  description: String,
  schema: SchemaDefinition[T],
  asyncHandler: SafeParameterExtractor => IO[Either[String, R]]
) {
  /**
   * Convert to synchronous ToolFunction for llm4s.
   */
  def toToolFunction: ToolFunction[T, R] = {
    ToolBuilder[T, R](name, description, schema)
      .withHandler { params =>
        asyncHandler(params).unsafeRunSync()
      }
      .build()
  }
}
```

### MCP Tool Examples

#### Web Search with Brave

```scala
// MCP tool automatically discovered
val braveSearchTool = mcpToolRegistry.loadToolsByName(Set("brave_web_search"))

// LLM can now use: brave_web_search(query="best restaurants Paris")
```

#### Wikipedia Lookup

```scala
// LLM can use: wikipedia(query="Eiffel Tower", language="en")
```

#### Google Maps Integration

```scala
// LLM can use: google_maps_distance(origin="Paris", destination="Lyon")
// LLM can use: google_maps_places(query="hotels near Eiffel Tower")
```

## Consequences

### Positive

1. **Standardized integration**: MCP provides consistent tool interface
2. **Tool discovery**: Automatically fetch available tools from MCP servers
3. **Sandboxed execution**: MCP servers run in Docker containers
4. **Reusable tools**: MCP tools work across different LLM frameworks
5. **Type-safe**: llm4s tool system ensures compile-time safety
6. **Functional**: Cats Effect IO for async operations
7. **Composable**: Can mix MCP tools with custom llm4s tools
8. **Testable**: Can mock MCP client for testing

### Negative

1. **Custom integration required**: No built-in MCP support in llm4s
2. **Blocking operations**: ToolFunction handlers are synchronous (must use `unsafeRunSync`)
3. **Schema conversion complexity**: Must map MCP JSON Schema to llm4s Schema
4. **Network dependency**: Requires MCP server to be running
5. **Additional infrastructure**: Must manage Docker containers for MCP
6. **Error handling complexity**: Bridge between MCP errors and llm4s errors

### Trade-offs

**Synchronous vs. Async**:
- **Sync (unsafeRunSync)**: Simple integration, blocks during tool execution
- **Async (IO)**: Non-blocking, but requires custom tool execution layer

**Tool Discovery**:
- **Dynamic (load on startup)**: Flexible, but slower startup
- **Static (configured)**: Fast, but less flexible

**For llm4s-tripper**:
- ✅ Use synchronous integration (simpler, acceptable for MVP)
- ✅ Load specific tools by name (control over which tools to use)
- ✅ Handle MCP errors gracefully
- ⚠️ Consider async integration for production

## Implementation Guidelines

### 1. Add HTTP Client Dependency

```scala
libraryDependencies ++= Seq(
  "org.http4s" %% "http4s-ember-client" % "0.23.31",
  "org.http4s" %% "http4s-circe" % "0.23.31"
)
```

### 2. Create MCP Client Module

```
src/main/scala/io/github/llm4s/tripper/mcp/
├── MCPClient.scala          // HTTP client for MCP server
├── MCPToolAdapter.scala     // Bridge to llm4s tools
├── MCPToolRegistry.scala    // Tool discovery and registration
└── MCPModels.scala          // Data models
```

### 3. Configure MCP Server

Ensure Docker Desktop MCP Gateway is running:

```bash
docker ps | grep mcp-gateway
# Should show container on port 9011
```

### 4. Load Tools on Startup

```scala
object Main extends IOApp {
  def run(args: List[String]): IO[ExitCode] = {
    EmberClientBuilder.default[IO].build.use { httpClient =>
      for {
        config <- ConfigLoader.load
        
        // Load MCP tools
        mcpRegistry = new MCPToolRegistry(httpClient, config.mcp)
        toolRegistry <- mcpRegistry.loadTools
        
        _ <- IO.println(s"Loaded ${toolRegistry.tools.size} MCP tools")
        
        // Create workflow with tools
        workflow <- TravelPlanningWithMCP.createWithMCP(
          client, config.mcp, httpClient
        )
        
        // Run workflow...
      } yield ExitCode.Success
    }
  }
}
```

### 5. Security Considerations

```scala
/**
 * Tool permission manager.
 */
class ToolPermissionManager(allowedTools: Set[String]) {
  def isAllowed(toolName: String): Boolean = {
    allowedTools.contains(toolName)
  }
  
  def filterTools(tools: Seq[ToolFunction[_, _]]): Seq[ToolFunction[_, _]] = {
    tools.filter(tool => isAllowed(tool.name))
  }
}

// Usage
val permissions = new ToolPermissionManager(Set(
  "brave_web_search",  // Allow
  "fetch",             // Allow
  "wikipedia"          // Allow
  // "execute_code"    // Deny (security risk)
))

val filteredTools: Seq[ToolFunction[_, _]] = permissions.filterTools(allMCPTools)
```

### 6. Testing with Mock MCP Server

```scala
class MockMCPClient extends MCPClient(null, "mock") {
  override def listTools: IO[List[MCPTool]] = IO.pure(List(
    MCPTool(
      name = "mock_search",
      description = "Mock search tool",
      inputSchema = ujson.Obj("type" -> "object")
    )
  ))
  
  override def invokeTool(name: String, arguments: ujson.Value): IO[MCPToolResult] = {
    IO.pure(MCPToolResult(
      content = List(MCPContent("text", Some("Mock search result"), None, None))
    ))
  }
}
```

## References

- llm4s Tool System: `llm4s-tool-system.md`
- llm4s Core API: ToolFunction, ToolRegistry, CompletionOptions
- Model Context Protocol Specification: https://modelcontextprotocol.io
- Tripper MCP Integration: Docker Desktop MCP Gateway
