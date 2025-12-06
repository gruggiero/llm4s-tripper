package io.github.llm4s.tripper.mcp

import cats.effect.IO
import cats.effect.kernel.Resource
import io.circe.Json
import org.llm4s.toolapi.ToolFunction
import org.llm4s.llmconnect.model.CompletionOptions
import org.llm4s.mcp.MCPServerConfig

/**
 * Registry for MCP tools using llm4s native client.
 * Uses MCPClientManagerLike trait for testability.
 */
class MCPToolRegistry(clientManager: MCPClientManagerLike) {

  /**
   * Constructor for backward compatibility with existing code.
   */
  def this(clientManager: MCPClientManager) = {
    this(clientManager: MCPClientManagerLike)
  }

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
          content = List(MCPContent(
            `type` = "text",
            text = Some(result.toString)
          )),
          isError = Some(false)
        )
      case None =>
        MCPToolResult(
          content = List(MCPContent(
            `type` = "text", 
            text = Some(s"Tool not found: $toolName")
          )),
          isError = Some(true),
          error = Some(s"Tool not found: $toolName")
        )
    }
  }

  // Compatibility methods for existing production code
  def getTools: IO[List[ToolFunction[?, ?]]] = IO.delay {
    clientManager.getAllTools
  }

  def getCompletionOptions: IO[CompletionOptions] = IO.delay {
    CompletionOptions(
      temperature = 0.7,
      topP = 1.0,
      maxTokens = Some(4000),
      tools = clientManager.getAllTools  // Include actual MCP tools
    )
  }
}

object MCPToolRegistry {
  
  /**
   * Create a managed resource for MCP tool registry with default configuration.
   */
  def defaultResource: Resource[IO, MCPToolRegistry] = {
    for {
      clientManager <- MCPClientManager.defaultResource
      registry = new MCPToolRegistry(clientManager)
    } yield registry
  }

  /**
   * Create a managed resource for MCP tool registry with custom servers.
   */
  def resource(serverConfigs: List[MCPServerConfig]): Resource[IO, MCPToolRegistry] = {
    for {
      clientManager <- MCPClientManager.resource(serverConfigs)
      registry = new MCPToolRegistry(clientManager)
    } yield registry
  }
}
