package io.github.llm4s.tripper.mcp

import cats.effect.IO
import cats.effect.kernel.Resource
import org.llm4s.toolapi._
import org.llm4s.llmconnect.model.CompletionOptions

import java.util.concurrent.atomic.AtomicReference

/**
 * Registry for managing MCP-backed tools with caching and filtering capabilities.
 * 
 * Provides a centralized way to discover, load, and manage tools from MCP servers,
 * converting them to llm4s ToolFunction format and integrating with CompletionOptions.
 * 
 * @param transport The MCP transport for communicating with the server
 * @param mcpConfig Configuration for tool filtering and behavior
 * @param adapter The tool adapter for converting MCP tools to llm4s format
 */
class MCPToolRegistry private[mcp](
  private val transport: MCPTransport,
  private val mcpConfig: MCPConfig,
  private val adapter: MCPToolAdapter
) {

  private val cachedTools = new AtomicReference[Seq[ToolFunction[?, ?]]](Seq.empty)
  private val lastRefreshTime = new AtomicReference[Long](0L)
  
  /**
   * Initialize the registry and discover available tools from the MCP server.
   * 
   * @return IO[Unit] that completes when initialization is done
   */
  def initialize: IO[Unit] = {
    for {
      _ <- IO.delay(adapter.initialize())
      tools <- IO.delay(adapter.getTools())
      filteredTools <- IO.delay(filterTools(tools))
      _ <- IO.delay(cachedTools.set(filteredTools))
      _ <- IO.delay(lastRefreshTime.set(System.currentTimeMillis()))
    } yield ()
  }.handleErrorWith { error =>
    IO.delay {
      println(s"Failed to initialize MCP tool registry: ${error.getMessage}")
      // Keep empty cache - graceful degradation
      cachedTools.set(Seq.empty)
    }
  }

  /**
   * Get all available tools as a sequence of ToolFunction instances.
   * 
   * @return Sequence of available tools (empty if not initialized or server unavailable)
   */
  def getTools: IO[Seq[ToolFunction[?, ?]]] = {
    IO.delay(cachedTools.get())
  }

  /**
   * Get tools formatted for llm4s CompletionOptions.
   * 
   * @return CompletionOptions containing the available tools
   */
  def getCompletionOptions: IO[CompletionOptions] = {
    getTools.map { tools =>
      CompletionOptions(tools = tools)
    }
  }

  /**
   * Get a specific tool by name.
   * 
   * @param toolName The name of the tool to retrieve
   * @return Option containing the tool if found
   */
  def getTool(toolName: String): IO[Option[ToolFunction[?, ?]]] = {
    getTools.map(_.find(_.name == toolName))
  }

  /**
   * Check if a specific tool is available.
   * 
   * @param toolName The name of the tool to check
   * @return Boolean indicating if the tool is available
   */
  def hasTool(toolName: String): IO[Boolean] = {
    getTool(toolName).map(_.isDefined)
  }

  /**
   * Refresh the tool cache by re-discovering tools from the MCP server.
   * 
   * @return IO[Unit] that completes when refresh is done
   */
  def refresh: IO[Unit] = {
    for {
      _ <- IO.delay(adapter.close()) // Clean up current state
      _ <- initialize // Re-initialize
    } yield ()
  }

  /**
   * Health check for the MCP transport.
   * 
   * @return IO[Boolean] indicating health status
   */
  def healthCheck: IO[Boolean] = {
    transport.healthCheck()
  }

  /**
   * Get the last time the tool cache was refreshed.
   * 
   * @return Timestamp in milliseconds of last refresh
   */
  def getLastRefreshTime: IO[Long] = {
    IO.delay(lastRefreshTime.get())
  }

  /**
   * Get the number of currently cached tools.
   * 
   * @return Number of tools in the cache
   */
  def getToolCount: IO[Int] = {
    IO.delay(cachedTools.get().size)
  }

  /**
   * Close the registry and release resources.
   */
  def close: IO[Unit] = {
    IO.delay {
      cachedTools.set(Seq.empty)
      lastRefreshTime.set(0L)
      adapter.close()
    }
  }

  /**
   * Filter tools based on the configuration's enabledTools set.
   * 
   * @param tools The complete list of tools from the adapter
   * @return Filtered list of tools
   */
  private def filterTools(tools: Seq[ToolFunction[?, ?]]): Seq[ToolFunction[?, ?]] = {
    if (mcpConfig.enabledTools.isEmpty) {
      tools
    } else {
      tools.filter(tool => mcpConfig.isToolEnabled(tool.name))
    }
  }
}

object MCPToolRegistry {

  /**
   * Create a resource that manages an MCPToolRegistry lifecycle.
   * 
   * @param mcpConfig Configuration for the MCP connection
   * @return Resource that provides an initialized MCPToolRegistry
   */
  def resource(mcpConfig: MCPConfig): Resource[IO, MCPToolRegistry] = {
    for {
      transport <- MCPTransport.create(mcpConfig)
      adapter = MCPToolAdapter(transport)
      registry <- Resource.make(
        IO.delay(new MCPToolRegistry(transport, mcpConfig, adapter))
      )(
        registry => registry.close.handleErrorWith(error => 
          IO.delay(println(s"Error closing MCP tool registry: ${error.getMessage}"))
        )
      )
      _ <- Resource.make(registry.initialize)(_ => IO.unit) // Initialize on acquire
    } yield registry
  }

  /**
   * Create a registry with default configuration.
   * 
   * @return Resource that provides an initialized MCPToolRegistry
   */
  def defaultResource: Resource[IO, MCPToolRegistry] = {
    resource(MCPConfig.default)
  }

  /**
   * Create a registry for testing.
   * 
   * @return Resource that provides an initialized MCPToolRegistry for testing
   */
  def testResource: Resource[IO, MCPToolRegistry] = {
    resource(MCPConfig.test)
  }

  /**
   * Create a registry with a custom MCP client (for testing/mocking).
   * 
   * @param mcpClient The MCP client to use
   * @param mcpConfig Configuration for the registry
   * @return Resource that provides an initialized MCPToolRegistry
   */
  def withClientResource(mcpClient: MCPClient, mcpConfig: MCPConfig): Resource[IO, MCPToolRegistry] = {
    // Create a transport that wraps the MCP client for backward compatibility
    val transport = JsonRpcTransport(mcpClient.httpClient, mcpConfig)
    val adapter = MCPToolAdapter(transport)
    Resource.make(
      for {
        registry <- IO.delay(new MCPToolRegistry(transport, mcpConfig, adapter))
        _ <- registry.initialize
      } yield registry
    )(
      registry => registry.close.handleErrorWith(error => 
        IO.delay(println(s"Error closing MCP tool registry: ${error.getMessage}"))
      )
    )
  }
}
