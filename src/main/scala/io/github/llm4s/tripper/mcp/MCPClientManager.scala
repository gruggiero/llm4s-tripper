package io.github.llm4s.tripper.mcp

import cats.effect.{IO, Resource}
import org.llm4s.mcp.{MCPClientImpl, MCPServerConfig}
import org.llm4s.toolapi.ToolFunction

/**
 * Wrapper around MCPClientImpl that implements MCPClientLike trait.
 */
private class MCPClientWrapper(impl: MCPClientImpl) extends MCPClientLike {
  override def getTools(): Seq[ToolFunction[?, ?]] = impl.getTools().getOrElse(Seq.empty)
  override def close(): Unit = impl.close()
  
  /** Access to underlying implementation for advanced use cases */
  def underlying: MCPClientImpl = impl
}

/**
 * Manages multiple MCP client connections using llm4s native clients.
 */
class MCPClientManager private (
  clients: Map[String, MCPClientImpl]
) extends MCPClientManagerLike {

  private val wrappedClients: Map[String, MCPClientWrapper] = 
    clients.map { case (name, impl) => name -> new MCPClientWrapper(impl) }

  /**
    * Get all available tools from all connected MCP servers.
    */
  def getAllTools: List[ToolFunction[?, ?]] = {
    clients.values.flatMap(client => client.getTools().getOrElse(Seq.empty)).toList
  }

  /**
    * Get tools from a specific MCP server.
    */
  def getToolsFromServer(serverName: String): Option[Seq[ToolFunction[?, ?]]] = {
    clients.get(serverName).flatMap(_.getTools().toOption)
  }

  /**
   * Get a specific client by server name.
   */
  def getClient(serverName: String): Option[MCPClientLike] = {
    wrappedClients.get(serverName)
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
