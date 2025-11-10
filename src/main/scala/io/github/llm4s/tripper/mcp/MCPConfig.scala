package io.github.llm4s.tripper.mcp

import scala.concurrent.duration._

/**
 * Configuration for MCP server connection and behavior.
 * 
 * @param host The MCP server host (default: localhost)
 * @param port The MCP server port (default: 9011)
 * @param enabledTools Set of tool names to enable (empty = all tools)
 * @param timeout Timeout for MCP requests
 * @param maxRetries Maximum number of retries for failed requests
 * @param retryDelay Delay between retries
 */
case class MCPConfig(
  host: String = "localhost",
  port: Int = 9011,
  enabledTools: Set[String] = Set.empty,
  timeout: FiniteDuration = 30.seconds,
  maxRetries: Int = 3,
  retryDelay: FiniteDuration = 1.second
) {
  /**
   * Get the base URL for the MCP server.
   */
  def baseUrl: String = s"http://$host:$port"
  
  /**
   * Check if a tool should be enabled based on the enabledTools filter.
   */
  def isToolEnabled(toolName: String): Boolean = {
    enabledTools.isEmpty || enabledTools.contains(toolName)
  }
}

object MCPConfig {
  /**
   * Default configuration for development.
   */
  def default: MCPConfig = MCPConfig()
  
  /**
   * Configuration for testing with mock server.
   */
  def test: MCPConfig = MCPConfig(
    host = "localhost",
    port = 9012, // Different port for testing
    timeout = 5.seconds,
    maxRetries = 1,
    retryDelay = 100.millis
  )
  
  /**
   * Configuration for production environment.
   */
  def production: MCPConfig = MCPConfig(
    host = "mcp-server", // Use Docker service name
    port = 9011,
    timeout = 60.seconds,
    maxRetries = 5,
    retryDelay = 2.seconds
  )
}
