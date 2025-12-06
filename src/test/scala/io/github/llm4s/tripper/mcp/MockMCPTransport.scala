package io.github.llm4s.tripper.mcp

import org.llm4s.mcp.{JsonRpcRequest, JsonRpcResponse, JsonRpcNotification, MCPTransportImpl}
import scala.collection.mutable

/**
 * Mock MCP transport implementation for testing purposes.
 *
 * This mock implements the MCPTransportImpl interface using in-memory request/response
 * handling, avoiding subprocess complexity while properly simulating the JSON-RPC protocol.
 *
 * Key features:
 * - Immediate response without process spawning delays
 * - Configurable responses for different methods
 * - Request history tracking for test assertions
 * - Proper JSON-RPC protocol simulation
 */
class MockMCPTransport private (
    val name: String,
    @annotation.nowarn private val shouldFail: Boolean = false,
    @annotation.nowarn private val failureMessage: String = "Connection failed",
    @annotation.nowarn private val customResponses: mutable.Map[String, org.llm4s.mcp.JsonRpcResponse] =
      mutable.Map.empty,
    @annotation.nowarn private val hasTools: Boolean = true
) extends MCPTransportImpl:

  private val logger         = new MockLogger()
  private val responses      = mutable.Map[String, JsonRpcResponse]()
  private val requestHistory = mutable.ListBuffer[JsonRpcRequest]()

  // Initialize default responses
  setupDefaultResponses()

  /**
   * Send a JSON-RPC request and return a mock response.
   *
   * This method simulates the MCP protocol by:
   * 1. Recording the request for test verification
   * 2. Returning a response with the same request ID
   * 3. Providing appropriate responses for common MCP methods
   */
  override def sendRequest(request: JsonRpcRequest): Either[String, JsonRpcResponse] =
    logger.debug(s"MockMCPTransport($name) received request: method=${request.method}, id=${request.id}")

    // Record request for test verification
    requestHistory += request

    // Generate response based on method and request ID
    val response = generateResponse(request)

    logger.debug(s"MockMCPTransport($name) sending response: id=${response.id}, success=${response.result.isDefined}")

    Right(response)

  /**
   * Send a JSON-RPC notification (no response expected).
   */
  override def sendNotification(notification: JsonRpcNotification): Either[String, Unit] =
    logger.debug(s"MockMCPTransport($name) received notification: method=${notification.method}")
    Right(())

  /**
   * Close the mock transport (no-op for testing).
   */
  override def close(): Unit =
    logger.debug(s"MockMCPTransport($name) closed")

  /**
   * Get the history of received requests for test verification.
   */
  def getRequestHistory: List[JsonRpcRequest] = requestHistory.toList

  /**
   * Set a custom response for a specific request ID.
   */
  def setResponse(requestId: String, response: JsonRpcResponse): Unit =
    responses(requestId) = response

  /**
   * Set a custom response for a specific method.
   */
  def setMethodResponse(method: String, response: JsonRpcResponse): Unit =
    responses(s"method:$method") = response

  /**
   * Clear all request history.
   */
  def clearHistory(): Unit =
    requestHistory.clear()

  /**
   * Generate appropriate response for the given request.
   */
  private def generateResponse(request: JsonRpcRequest): JsonRpcResponse =
    val requestId = request.id.toString

    // Check for method-specific response first
    responses.get(s"method:${request.method}") match
      case Some(response) => response.copy(id = request.id)
      case None           =>
        // Check for request ID specific response
        responses.get(requestId) match
          case Some(response) => response
          case None           => generateDefaultResponse(request)

  /**
   * Generate default responses for common MCP methods.
   */
  private def generateDefaultResponse(request: JsonRpcRequest): JsonRpcResponse =
    request.method match
      case "initialize" =>
        JsonRpcResponse(
          jsonrpc = "2.0",
          id = request.id,
          result = Some(
            ujson.Obj(
              "protocolVersion" -> ujson.Str("2024-11-05"),
              "capabilities" -> ujson.Obj(
                "tools" -> ujson.Obj()
              ),
              "serverInfo" -> ujson.Obj(
                "name"    -> ujson.Str(s"mock-$name"),
                "version" -> ujson.Str("1.0.0")
              )
            )
          ),
          error = None
        )

      case "tools/list" =>
        JsonRpcResponse(
          jsonrpc = "2.0",
          id = request.id,
          result = Some(
            ujson.Obj(
              "tools" -> ujson.Arr(
                ujson.Obj(
                  "name"        -> ujson.Str(s"${name}-test-tool"),
                  "description" -> ujson.Str("Test tool for mock MCP server"),
                  "inputSchema" -> ujson.Obj(
                    "type" -> ujson.Str("object"),
                    "properties" -> ujson.Obj(
                      "query" -> ujson.Obj(
                        "type" -> ujson.Str("string")
                      )
                    )
                  )
                )
              )
            )
          ),
          error = None
        )

      case _ =>
        // Default response for unknown methods
        JsonRpcResponse(
          jsonrpc = "2.0",
          id = request.id,
          result = Some(ujson.Obj()),
          error = None
        )

  /**
   * Setup default responses for common test scenarios.
   */
  private def setupDefaultResponses(): Unit =
    // These will be used as fallbacks for specific request IDs if needed
    responses("default") = JsonRpcResponse(
      jsonrpc = "2.0",
      id = "1",
      result = Some(ujson.Obj()),
      error = None
    )

  /**
   * Simple mock logger for debugging test issues.
   */
  private class MockLogger:
    def debug(message: String): Unit = {
      // Uncomment for debugging during test development
      // println(s"[DEBUG] $message")
    }

/**
 * Companion object for creating mock transports with common configurations.
 */
object MockMCPTransport:

  /**
   * Create a mock transport with standard test responses.
   */
  def standard(name: String): MockMCPTransport =
    new MockMCPTransport(name)

  /**
   * Create a mock transport with custom responses.
   */
  def withResponses(name: String, responses: Map[String, JsonRpcResponse]): MockMCPTransport =
    new MockMCPTransport(name):
      private val localRequestHistory = mutable.ListBuffer[JsonRpcRequest]()

      override def sendRequest(request: JsonRpcRequest): Either[String, JsonRpcResponse] =
        localRequestHistory += request
        responses.get(request.method) match
          case Some(response) => Right(response)
          case None           => Left(s"No response configured for method: ${request.method}")

      override def getRequestHistory: List[JsonRpcRequest] = localRequestHistory.toList

  /**
   * Create a mock transport that simulates connection errors.
   */
  def failing(name: String, errorMessage: String): MockMCPTransport =
    new MockMCPTransport(name):
      override def sendRequest(request: JsonRpcRequest): Either[String, JsonRpcResponse] =
        Left(errorMessage)

  /**
   * Create a mock transport with empty tools list.
   */
  def emptyTools(name: String): MockMCPTransport =
    new MockMCPTransport(name):
      private val localRequestHistory = mutable.ListBuffer[JsonRpcRequest]()

      override def sendRequest(request: JsonRpcRequest): Either[String, JsonRpcResponse] =
        localRequestHistory += request
        request.method match
          case "tools/list" =>
            Right(
              JsonRpcResponse(
                jsonrpc = "2.0",
                id = request.id,
                result = Some(ujson.Obj("tools" -> ujson.Arr())),
                error = None
              )
            )
          case _ => super.sendRequest(request)

      override def getRequestHistory: List[JsonRpcRequest] = localRequestHistory.toList
