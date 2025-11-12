package io.github.llm4s.tripper.mcp

import scala.concurrent.duration._

/**
 * Configuration for MCP server connection and behavior.
 * 
 * @param host The MCP server host (default: localhost)
 * @param port The MCP server port (default: 9011)
 * @param transportType Transport mechanism: "json-rpc" or "sse"
 * @param enabledTools Set of tool names to enable (empty = all tools)
 * @param timeout Timeout for MCP requests
 * @param maxRetries Maximum number of retries for failed requests
 * @param retryDelay Delay between retries
 */
case class MCPConfig(
  host: String = "localhost",
  port: Int = 9011,
  transportType: String = "json-rpc",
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
   * Default configuration for development with real MCP server via Docker MCP Gateway.
   */
  def default: MCPConfig = MCPConfig(
    host = "localhost",
    port = 9011,
    transportType = "sse" // Use Docker MCP Gateway
  )
  
  /**
   * Configuration for testing with mock server.
   */
  def test: MCPConfig = MCPConfig(
    host = "localhost",
    port = 9012, // Different port for testing
    transportType = "json-rpc", // Use MockMCPServer
    timeout = 5.seconds,
    maxRetries = 1,
    retryDelay = 100.millis
  )
  
  /**
   * Configuration for production environment with Docker MCP Gateway.
   */
  def production: MCPConfig = MCPConfig(
    host = "localhost", // Docker MCP Gateway
    port = 9011,
    transportType = "sse", // Use Docker MCP Gateway
    timeout = 60.seconds,
    maxRetries = 5,
    retryDelay = 2.seconds
  )
  
  /**
   * Configuration for local development with MockMCPServer.
   */
  def mock: MCPConfig = MCPConfig(
    host = "localhost",
    port = 9012, // MockMCPServer port
    transportType = "json-rpc", // Use MockMCPServer
    timeout = 30.seconds,
    maxRetries = 3,
    retryDelay = 1.second
  )
  
  /**
   * Get configuration based on environment variable.
   * Uses Docker MCP Gateway in production, mock server for testing.
   */
  def fromEnvironment: MCPConfig = {
    val env = sys.env.get("TRIPPER_ENV").getOrElse("development")
    val useRealMCP = sys.env.get("USE_REAL_MCP").contains("true")
    
    (env.toLowerCase, useRealMCP) match {
      case ("production", _) => production
      case ("test", _) => test
      case ("development", true) => default // Use Docker MCP Gateway
      case ("development", false) => mock // Use MockMCPServer for development
      case _ => mock // Default to mock for safety
    }
  }
}
