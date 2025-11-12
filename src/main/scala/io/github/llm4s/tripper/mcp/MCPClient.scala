package io.github.llm4s.tripper.mcp

import cats.effect.IO
import cats.effect.kernel.Resource
import org.http4s._
import org.http4s.client.Client
import org.http4s.circe._
import org.typelevel.ci._
import io.circe._
import io.circe.syntax._
import retry._
import retry.RetryPolicies._

/**
 * Client for communicating with MCP servers via HTTP/JSON-RPC.
 * 
 * Provides methods to list available tools and invoke tools with
 * proper error handling, retries, and timeout management.
 */
class MCPClient(
  val httpClient: Client[IO],
  config: MCPConfig
) {

  /**
   * List available tools from MCP server.
   * 
   * @return IO containing list of available tools
   */
  def listTools: IO[List[MCPTool]] = {
    val request = MCPRequest(
      id = Some("list-tools"),
      method = "tools/list",
      params = Some(Json.obj())
    )
    
    executeRequest[MCPToolList](request).map(_.tools)
  }

  /**
   * Invoke an MCP tool with the given arguments.
   * 
   * @param name The name of the tool to invoke
   * @param arguments The arguments to pass to the tool
   * @return IO containing the tool execution result
   */
  def invokeTool(name: String, arguments: Json): IO[MCPToolResult] = {
    val invocation = MCPToolInvocation(name, arguments)
    val request = MCPRequest(
      id = Some(s"invoke-$name"),
      method = "tools/call",
      params = Some(invocation.asJson)
    )
    
    executeRequest[MCPToolResult](request)
  }

  /**
   * Execute a JSON-RPC request with retry logic and error handling.
   * 
   * @param request The MCP request to execute
   * @tparam T The expected response type
   * @return IO containing the parsed response
   */
  private def executeRequest[T: Decoder](request: MCPRequest): IO[T] = {
    val policy = limitRetries[IO](config.maxRetries).join(exponentialBackoff[IO](config.retryDelay))
    
    retryingOnAllErrors(
      policy = policy,
      onError = (error: Throwable, details: RetryDetails) => 
        IO.delay {
          // Log retry attempts if needed
          val errorMessage = if (error != null) error.getMessage else "null error"
          println(s"Retrying MCP request after error: $errorMessage, attempt: $details")
        }
    ) {
      makeRequest[T](request)
    }.handleErrorWith { error =>
      IO.raiseError(MCPClientError(s"Failed to execute MCP request after ${config.maxRetries} retries: ${error.getMessage}", error))
    }
  }

  /**
   * Make a raw JSON request to the MCP server.
   * This method is used by the transport abstraction layer.
   * 
   * @param request The JSON request to execute
   * @return IO containing the raw JSON response
   */
  def makeRequest(request: io.circe.Json): IO[io.circe.Json] = {
    val httpRequest = Request[IO](
      method = Method.POST,
      uri = Uri.unsafeFromString(s"${config.baseUrl}/mcp")
    ).withEntity(request)
    .withHeaders(Header.Raw(ci"Content-Type", "application/json"))

    httpClient.expect[io.circe.Json](httpRequest)
  }

  /**
   * Health check for the MCP server.
   * 
   * @return IO containing true if server is healthy, false otherwise
   */
  def healthCheck: IO[Boolean] = {
    val healthRequest = Request[IO](
      method = Method.GET,
      uri = Uri.unsafeFromString(s"${config.baseUrl}/health")
    )

    httpClient.status(healthRequest).map(_.isSuccess).handleErrorWith { _ =>
      IO.pure(false)
    }
  }

  /**
   * Make a single HTTP request to the MCP server.
   * 
   * @param request The MCP request to execute
   * @tparam T The expected response type
   * @return IO containing the parsed response
   */
  private def makeRequest[T: Decoder](request: MCPRequest): IO[T] = {
    val httpRequest = Request[IO](
      method = Method.POST,
      uri = Uri.unsafeFromString(s"${config.baseUrl}/mcp")
    ).withEntity(request.asJson)
    .withHeaders(Header.Raw(ci"Content-Type", "application/json"))

    httpClient.expect[MCPResponse](httpRequest)(jsonOf[IO, MCPResponse]).flatMap { response =>
      response.result match {
        case Some(resultJson) =>
          resultJson.as[T] match {
            case Right(value) => IO.pure(value)
            case Left(error) => IO.raiseError(MCPClientError(s"Failed to parse response: ${error.getMessage}", error))
          }
        case None =>
          response.error match {
            case Some(mcpError) => IO.raiseError(MCPClientError(s"MCP server error: ${mcpError.message}", new RuntimeException(mcpError.message)))
            case None => IO.raiseError(MCPClientError("MCP response missing both result and error", new RuntimeException("Invalid MCP response")))
          }
      }
    }.timeoutTo(config.timeout, IO.raiseError(MCPClientError(s"Request timed out after ${config.timeout}", new java.util.concurrent.TimeoutException(s"Request timed out after ${config.timeout}"))))
  }
}

object MCPClient {
  
  /**
   * Create an MCP client with the given HTTP client and configuration.
   * 
   * @param httpClient The HTTP client to use for requests
   * @param config The MCP configuration
   * @return A new MCP client instance
   */
  def create(httpClient: Client[IO], config: MCPConfig): MCPClient = {
    new MCPClient(httpClient, config)
  }

  /**
   * Create an MCP client with default configuration.
   * 
   * @param httpClient The HTTP client to use for requests
   * @param host The MCP server host
   * @param port The MCP server port
   * @return A new MCP client instance
   */
  def create(
    httpClient: Client[IO], 
    host: String = "localhost", 
    port: Int = 9011
  ): MCPClient = {
    create(httpClient, MCPConfig(host = host, port = port))
  }

  /**
   * Create a resource that manages the MCP client lifecycle.
   * 
   * @param config The MCP configuration
   * @return Resource that provides an MCP client
   */
  def resource(config: MCPConfig): Resource[IO, MCPClient] = {
    org.http4s.ember.client.EmberClientBuilder.default[IO].build.map { httpClient =>
      create(httpClient, config)
    }
  }
}

/**
 * MCP client error types.
 */
sealed trait MCPClientError extends Throwable {
  def message: String
  def cause: Throwable
}

object MCPClientError {
  
  case class NetworkError(message: String, cause: Throwable) extends Exception(message, cause) with MCPClientError
  case class ParseError(message: String, cause: Throwable) extends Exception(message, cause) with MCPClientError
  case class ServerError(message: String, cause: Throwable) extends Exception(message, cause) with MCPClientError
  case class TimeoutError(message: String, cause: Throwable) extends Exception(message, cause) with MCPClientError
  case class ConfigurationError(message: String, cause: Throwable) extends Exception(message, cause) with MCPClientError

  def apply(message: String, cause: Throwable): MCPClientError = {
    if (cause != null && cause.isInstanceOf[java.net.ConnectException]) {
      NetworkError(message, cause)
    } else if (cause != null && cause.isInstanceOf[java.util.concurrent.TimeoutException]) {
      TimeoutError(message, cause)
    } else if (cause != null && (cause.getMessage != null && (cause.getMessage.contains("parse") || cause.getMessage.contains("decode")))) {
      ParseError(message, cause)
    } else if (cause != null && (cause.getMessage != null && (cause.getMessage.contains("server error") || cause.getMessage.contains("MCP server")))) {
      ServerError(message, cause)
    } else if (message.contains("timeout")) {
      TimeoutError(message, cause)
    } else {
      NetworkError(message, cause)
    }
  }
}
