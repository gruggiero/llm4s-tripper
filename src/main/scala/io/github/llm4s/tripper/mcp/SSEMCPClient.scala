package io.github.llm4s.tripper.mcp

import cats.effect.IO
import io.circe.Json
import io.circe.parser._
import org.http4s._
import org.http4s.client.Client
import org.http4s.circe._
import org.typelevel.ci._

/**
 * SSE-based MCP client for communicating with Docker MCP Gateway
 */
class SSEMCPClient(config: MCPConfig) {
  
  private val mcpEndpoint = Uri.unsafeFromString(s"${config.baseUrl}/mcp")
  private val healthEndpoint = Uri.unsafeFromString(s"${config.baseUrl}/health")
  
  /**
   * Send a request to Docker MCP Gateway and wait for SSE response
   */
  def sendRequest(request: Json): IO[Json] = {
    org.http4s.ember.client.EmberClientBuilder.default[IO].build.use { client =>
      sendSSERequest(client, request)
    }
  }
  
  /**
   * Health check for Docker MCP Gateway
   */
  def healthCheck(): IO[Boolean] = {
    org.http4s.ember.client.EmberClientBuilder.default[IO].build.use { client =>
      checkHealth(client)
    }
  }
  
  /**
   * List available tools from Docker MCP Gateway
   */
  def listTools(): IO[List[MCPTool]] = {
    val listToolsRequest = Json.obj(
      "jsonrpc" -> Json.fromString("2.0"),
      "id" -> Json.fromString("list-tools"),
      "method" -> Json.fromString("tools/list"),
      "params" -> Json.obj()
    )
    
    sendRequest(listToolsRequest).flatMap { response =>
      response.hcursor.downField("result").downField("tools").as[List[MCPTool]] match {
        case Right(tools) => IO.pure(tools)
        case Left(error) => IO.raiseError(new RuntimeException(s"Failed to parse tools list: $error"))
      }
    }
  }
  
  private def sendSSERequest(client: Client[IO], request: Json): IO[Json] = {
    val requestId = extractRequestId(request)
    
    // POST the request to MCP endpoint
    val postRequest = Request[IO](Method.POST)
      .withEntity(request)
      .withUri(mcpEndpoint)
      .withHeaders(Headers(
        Header.Raw(ci"Accept", "text/event-stream"),
        Header.Raw(ci"Cache-Control", "no-cache"),
        Header.Raw(ci"Connection", "keep-alive")
      ))
    
    client.expect[String](postRequest).flatMap { sseResponse =>
      parseSSEResponse(sseResponse, requestId)
    }
  }
  
  private def checkHealth(client: Client[IO]): IO[Boolean] = {
    val healthRequest = Request[IO](Method.GET).withUri(healthEndpoint)
    
    client.status(healthRequest).map(_.isSuccess).handleErrorWith { _ =>
      IO.pure(false)
    }
  }
  
  private def parseSSEResponse(sseResponse: String, expectedId: String): IO[Json] = {
    val lines = sseResponse.split("\n")
    val dataLines = lines.filter(_.startsWith("data: "))
    
    if (dataLines.isEmpty) {
      IO.raiseError(new RuntimeException("No data in SSE response"))
    } else {
      // Parse the last data line as JSON
      val lastDataLine = dataLines.last.drop(6) // Remove "data: " prefix
      
      parse(lastDataLine) match {
        case Right(json) => 
          // Verify the response ID matches our request
          if (responseIdMatches(json, expectedId)) {
            IO.pure(json)
          } else {
            IO.raiseError(new RuntimeException(s"Response ID mismatch. Expected: $expectedId, Got: ${extractResponseId(json)}"))
          }
        case Left(error) => 
          IO.raiseError(new RuntimeException(s"Failed to parse SSE response: ${error.getMessage}"))
      }
    }
  }
  
  private def extractRequestId(request: Json): String = {
    (request \\ "id").headOption.flatMap(_.asString).getOrElse("unknown")
  }
  
  private def extractResponseId(response: Json): String = {
    (response \\ "id").headOption.flatMap(_.asString).getOrElse("unknown")
  }
  
  private def responseIdMatches(response: Json, expectedId: String): Boolean = {
    extractResponseId(response) == expectedId
  }
}

/**
 * Companion object for SSEMCPClient
 */
object SSEMCPClient {
  
  /**
   * Create a new SSEMCPClient with the given configuration
   */
  def create(config: MCPConfig): IO[SSEMCPClient] = {
    IO.pure(new SSEMCPClient(config))
  }
  
  /**
   * Test connection to Docker MCP Gateway
   */
  def testConnection(config: MCPConfig): IO[Boolean] = {
    create(config).flatMap { client =>
      client.healthCheck()
    }
  }
}
