package io.github.llm4s.tripper.mcp

import cats.effect.{IO, Resource}
import org.llm4s.toolapi.ToolFunction
import scala.util.{Try, Success, Failure}

/**
 * Test-specific MCP client manager that uses MockMCPTransport instead of real stdio processes.
 * 
 * This class provides the same interface as MCPClientManager but uses in-memory mocks
 * for reliable testing without subprocess complexity or hanging issues.
 */
class TestMCPClientManager private (
  private val mockTransports: Map[String, MockMCPTransport],
  private val clients: Map[String, MockMCPClient]
) {

  /**
   * Get all available tools from all connected MCP servers.
   */
  def getAllTools: List[ToolFunction[?, ?]] = {
    clients.values.flatMap(_.getTools()).toList
  }

  /**
   * Get tools from a specific MCP server.
   */
  def getToolsFromServer(serverName: String): Option[Seq[ToolFunction[?, ?]]] = {
    clients.get(serverName).map(_.getTools())
  }

  /**
   * Get a specific client by server name.
   */
  def getClient(serverName: String): Option[MockMCPClient] = {
    clients.get(serverName)
  }

  /**
   * Get the mock transport for a specific server (useful for test verification).
   */
  def getMockTransport(serverName: String): Option[MockMCPTransport] = {
    mockTransports.get(serverName)
  }

  /**
   * List all connected server names.
   */
  def getServerNames: Set[String] = {
    clients.keySet
  }

  /**
   * Check if a specific server is connected.
   */
  def hasServer(serverName: String): Boolean = {
    clients.contains(serverName)
  }

  /**
   * Close all client connections.
   */
  def closeAll(): Unit = {
    clients.values.foreach(_.close())
    mockTransports.values.foreach(_.close())
  }
}

/**
 * Mock MCP client that uses MockMCPTransport for testing.
 */
class MockMCPClient(
  private val transport: MockMCPTransport,
  private val serverName: String
) {

  private var initialized = false
  private var tools: List[ToolFunction[?, ?]] = List.empty

  /**
   * Initialize the client by performing the MCP handshake.
   */
  def initialize(): Either[String, Unit] = {
    if (initialized) {
      Right(())
    } else {
      // Send initialize request
      val initRequest = createInitializeRequest()
      transport.sendRequest(initRequest) match {
        case Right(_) =>
          // Send tools/list request
          val toolsRequest = createToolsListRequest()
          transport.sendRequest(toolsRequest) match {
            case Right(response) =>
              parseToolsResponse(response) match {
                case Right(parsedTools) =>
                  tools = parsedTools
                  initialized = true
                  Right(())
                case Left(error) =>
                  Left(s"Failed to parse tools response: $error")
              }
            case Left(error) =>
              Left(s"Failed to list tools: $error")
          }
        case Left(error) =>
          Left(s"Failed to initialize: $error")
      }
    }
  }

  /**
   * Get the list of available tools.
   */
  def getTools(): List[ToolFunction[?, ?]] = {
    if (!initialized) {
      throw new IllegalStateException(s"Client $serverName not initialized")
    }
    tools
  }

  /**
   * Execute a tool call.
   */
  @annotation.nowarn("msg=unused")
  def executeTool(toolName: String, _arguments: Map[String, Any]): Either[String, Any] = {
    if (!initialized) {
      Left(s"Client $serverName not initialized")
    } else {
      val request = createToolCallRequest(toolName)
      transport.sendRequest(request) match {
        case Right(response) =>
          parseToolResponse(response)
        case Left(error) =>
          Left(s"Tool execution failed: $error")
      }
    }
  }

  /**
   * Close the client.
   */
  def close(): Unit = {
    transport.close()
  }

  // Private helper methods for creating requests and parsing responses

  private def createInitializeRequest() = {
    org.llm4s.mcp.JsonRpcRequest(
      jsonrpc = "2.0",
      id = "1",
      method = "initialize",
      params = None
    )
  }

  private def createToolsListRequest() = {
    org.llm4s.mcp.JsonRpcRequest(
      jsonrpc = "2.0",
      id = "2",
      method = "tools/list",
      params = None
    )
  }

  private def createToolCallRequest(toolName: String) = {
    org.llm4s.mcp.JsonRpcRequest(
      jsonrpc = "2.0",
      id = "3",
      method = s"tools/call/$toolName",
      params = None
    )
  }

  private def parseToolsResponse(response: org.llm4s.mcp.JsonRpcResponse): Either[String, List[ToolFunction[?, ?]]] = {
    response.result match {
      case Some(json) =>
        Try {
          json.obj.get("tools") match {
            case Some(_) =>
              // Return server-specific mock tool list for testing purposes
              val toolName = s"${serverName}-mock-tool"
              List(new ToolFunction[String, String](
                name = toolName,
                description = s"Mock tool for $serverName",
                schema = org.llm4s.toolapi.StringSchema(s"Mock tool for $serverName"),
                handler = _ => Right("mock result")
              ))
            case None => List.empty
          }
        } match {
          case Success(tools) => Right(tools)
          case Failure(error) => Left(s"Failed to parse tools: ${error.getMessage}")
        }
      case None => Left("No result in tools response")
    }
  }

  private def parseToolResponse(response: org.llm4s.mcp.JsonRpcResponse): Either[String, Any] = {
    response.result match {
      case Some(json) => Right(json)
      case None => Left("No result in tool response")
    }
  }
}

/**
 * Companion object for creating test MCP client managers.
 */
object TestMCPClientManager {

  /**
   * Create a test resource with standard mock servers.
   */
  def testResource: Resource[IO, TestMCPClientManager] = {
    Resource.make(createTestManager())(manager => IO.delay(manager.closeAll()))
  }

  /**
   * Create a test resource with custom mock configurations.
   */
  def testResourceWithServers(serverNames: List[String]): Resource[IO, TestMCPClientManager] = {
    Resource.make(createTestManagerWithServers(serverNames))(manager => IO.delay(manager.closeAll()))
  }

  /**
   * Create a test resource with failing mock servers (for error testing).
   */
  def failingTestResource(errorMessage: String): Resource[IO, TestMCPClientManager] = {
    Resource.make(createFailingTestManager(errorMessage))(manager => IO.delay(manager.closeAll()))
  }

  private def createTestManager(): IO[TestMCPClientManager] = {
    createTestManagerWithServers(List("test-server-1", "test-server-2"))
  }

  private def createTestManagerWithServers(serverNames: List[String]): IO[TestMCPClientManager] = {
    IO.delay {
      val mockTransports = serverNames.map { name =>
        name -> MockMCPTransport.standard(name)
      }.toMap

      val clients = mockTransports.map { case (name, transport) =>
        val client = new MockMCPClient(transport, name)
        client.initialize() match {
          case Right(_) => 
            println(s"✅ Successfully connected to mock MCP server: $name")
            name -> client
          case Left(error) =>
            println(s"❌ Failed to connect to mock MCP server $name: $error")
            throw new RuntimeException(s"Failed to initialize mock client $name: $error")
        }
      }

      new TestMCPClientManager(mockTransports, clients)
    }
  }

  private def createFailingTestManager(errorMessage: String): IO[TestMCPClientManager] = {
    IO.delay {
      val failingTransport = MockMCPTransport.failing("failing-server", errorMessage)
      val client = new MockMCPClient(failingTransport, "failing-server")
      
      // Don't initialize - let it fail during test
      val mockTransports = Map("failing-server" -> failingTransport)
      val clients = Map("failing-server" -> client)
      
      new TestMCPClientManager(mockTransports, clients)
    }
  }
}
