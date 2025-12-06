package io.github.llm4s.tripper.mcp

import scala.concurrent.duration._

/**
 * Configuration for MCP server connection and behavior.
 * 
 * Updated for llm4s native stdio transport - HTTP endpoint configurations removed.
 * 
 * @param enabledTools Set of tool names to enable (empty = all tools)
 * @param timeout Timeout for MCP requests
 * @param maxRetries Maximum number of retries for failed requests
 * @param retryDelay Delay between retries
 */
case class MCPConfig(
  enabledTools: Set[String] = Set.empty,
  timeout: FiniteDuration = 30.seconds,
  maxRetries: Int = 3,
  retryDelay: FiniteDuration = 1.second
) {
  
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
   * Configuration for testing with shorter timeouts.
   */
  def test: MCPConfig = MCPConfig(
    timeout = 5.seconds,
    maxRetries = 1,
    retryDelay = 100.millis
  )
  
  /**
   * Configuration for production environment.
   */
  def production: MCPConfig = MCPConfig(
    timeout = 60.seconds,
    maxRetries = 3,
    retryDelay = 1.second
  )
  
  /**
   * Get configuration based on environment variable.
   */
  def fromEnvironment: MCPConfig = {
    val env = sys.env.get("TRIPPER_ENV").getOrElse("development")
    
    env.toLowerCase match {
      case "production" => production
      case "test" => test
      case _ => default
    }
  }
}
