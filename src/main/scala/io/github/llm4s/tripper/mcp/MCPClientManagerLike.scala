package io.github.llm4s.tripper.mcp

import org.llm4s.toolapi.ToolFunction

/**
 * Trait defining the interface for an MCP client.
 * This allows for both production MCPClientImpl and test implementations.
 */
trait MCPClientLike {
  /**
   * Get all available tools from this client.
   */
  def getTools(): Seq[ToolFunction[?, ?]]
  
  /**
   * Close the client connection.
   */
  def close(): Unit
}

/**
 * Trait defining the interface for MCP client management.
 * This allows for both production MCPClientManager and test implementations.
 */
trait MCPClientManagerLike {

  /**
   * Get all available tools from all connected MCP servers.
   */
  def getAllTools: List[ToolFunction[?, ?]]

  /**
   * Get tools from a specific MCP server.
   */
  def getToolsFromServer(serverName: String): Option[Seq[ToolFunction[?, ?]]]

  /**
   * Get a specific client by server name.
   */
  def getClient(serverName: String): Option[MCPClientLike]

  /**
   * Close all client connections.
   */
  def closeAll(): Unit
}
