package io.github.llm4s.tripper.mcp

import org.llm4s.mcp.MCPServerConfig
import scala.concurrent.duration._

/**
 * Registry of MCP servers available for the tripper application.
 * Uses llm4s native stdio transport for direct server communication.
 * 
 * This replaces the problematic Docker MCP Gateway approach with
 * direct stdio connections to individual MCP servers, following the
 * same pattern used by Embabel tripper.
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
      "google-maps-mcp"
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

  /**
   * Default servers for trip planning functionality.
   */
  val defaultServers: List[MCPServerConfig] = List(
    googleMaps,
    braveSearch,
    wikipedia,
    airbnb
  )

  /**
   * Get server configuration by name.
   */
  def getServer(name: String): Option[MCPServerConfig] = {
    allServers.find(_.name == name)
  }

  /**
   * Parse enabled servers from configuration string.
   * 
   * @param enabledServers Comma-separated list of server names
   * @return List of server configurations
   */
  def parseEnabledServers(enabledServers: String): List[MCPServerConfig] = {
    if (enabledServers.trim.isEmpty) {
      defaultServers
    } else {
      val serverNames = enabledServers.split(",").map(_.trim).toSet
      allServers.filter(server => serverNames.contains(server.name))
    }
  }
}
