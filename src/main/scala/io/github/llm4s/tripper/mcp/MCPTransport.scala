package io.github.llm4s.tripper.mcp

import cats.effect.IO
import cats.effect.kernel.Resource
import io.circe.Json
import io.circe.syntax._

/**
 * Abstraction for different MCP transport mechanisms
 */
sealed trait MCPTransport {
  def sendRequest(request: Json): IO[Json]
  def healthCheck(): IO[Boolean]
  def listTools(): IO[List[MCPTool]]
}

/**
 * HTTP/JSON-RPC transport for MockMCPServer
 */
case class JsonRpcTransport(client: org.http4s.client.Client[IO], config: MCPConfig) extends MCPTransport {
  
  private val mcpClient = new MCPClient(client, config)
  
  override def sendRequest(request: Json): IO[Json] = {
    mcpClient.makeRequest(request)
  }
  
  override def healthCheck(): IO[Boolean] = {
    mcpClient.healthCheck
  }
  
  override def listTools(): IO[List[MCPTool]] = {
    mcpClient.listTools
  }
}

/**
 * SSE transport for Docker MCP Gateway
 */
case class SSETransport(config: MCPConfig) extends MCPTransport {
  
  private val sseClient = new SSEMCPClient(config)
  
  override def sendRequest(request: Json): IO[Json] = {
    sseClient.sendRequest(request)
  }
  
  override def healthCheck(): IO[Boolean] = {
    sseClient.healthCheck()
  }
  
  override def listTools(): IO[List[MCPTool]] = {
    sseClient.listTools()
  }
}

/**
 * Factory for creating appropriate transport based on configuration
 */
object MCPTransport {
  
  def create(config: MCPConfig): Resource[IO, MCPTransport] = {
    config.transportType match {
      case "json-rpc" => 
        org.http4s.ember.client.EmberClientBuilder.default[IO].build.map { client =>
          JsonRpcTransport(client, config)
        }
      case "sse" => 
        Resource.pure(SSETransport(config))
      case unknown => 
        Resource.eval(IO.raiseError(new IllegalArgumentException(s"Unknown transport type: $unknown")))
    }
  }
}

/**
 * Mock Transport for testing
 */
case class MockMCPTransport(
  healthResult: Boolean = true,
  tools: List[MCPTool] = List.empty
) extends MCPTransport {
  override def sendRequest(request: Json): IO[Json] = {
    // Parse the request method to handle different types of requests
    val method = request.hcursor.downField("method").as[String].toOption
    
    method match {
      case Some("tools/call") =>
        // Handle tool invocation
        handleToolInvocation(request)
      case Some("tools/list") =>
        // Handle tool listing
        IO.pure(Json.obj("result" -> Json.obj("tools" -> tools.asJson)))
      case _ =>
        // Default empty response for other requests
        IO.pure(Json.obj())
    }
  }
  
  private def handleToolInvocation(request: Json): IO[Json] = {
    val params = request.hcursor.downField("params")
    val toolName = params.downField("name").as[String].toOption
    val arguments = params.downField("arguments").as[Json].toOption.getOrElse(Json.obj())
    
    toolName match {
      case Some("search") =>
        val query = arguments.hcursor.downField("query").as[String]
        if (query.isLeft) {
          IO.raiseError(new RuntimeException("Missing required argument: query"))
        } else {
          val limit = arguments.hcursor.downField("limit").as[Int].getOrElse(5)
          IO.pure(Json.obj(
            "content" -> Json.arr(Json.obj(
              "type" -> Json.fromString("text"),
              "text" -> Json.fromString(s"Found ${limit} results for query: ${query.getOrElse("")}")
            ))
          ))
        }
      case Some("ping") =>
        IO.pure(Json.obj(
          "content" -> Json.arr(Json.obj(
            "type" -> Json.fromString("text"),
            "text" -> Json.fromString("pong")
          ))
        ))
      case Some("fetch_url") =>
        val url = arguments.hcursor.downField("url").as[String].getOrElse("")
        IO.pure(Json.obj(
          "content" -> Json.arr(Json.obj(
            "type" -> Json.fromString("text"),
            "text" -> Json.fromString(s"Fetched content from: ${url}")
          ))
        ))
      case Some("string_tool") =>
        IO.pure(Json.obj(
          "content" -> Json.arr(Json.obj(
            "type" -> Json.fromString("text"),
            "text" -> Json.fromString("A string parameter")
          ))
        ))
      case Some("int_tool") =>
        IO.pure(Json.obj(
          "content" -> Json.arr(Json.obj(
            "type" -> Json.fromString("text"),
            "text" -> Json.fromString("An integer parameter")
          ))
        ))
      case Some("bool_tool") =>
        IO.pure(Json.obj(
          "content" -> Json.arr(Json.obj(
            "type" -> Json.fromString("text"),
            "text" -> Json.fromString("A boolean parameter")
          ))
        ))
      case Some("array_tool") =>
        IO.pure(Json.obj(
          "content" -> Json.arr(Json.obj(
            "type" -> Json.fromString("text"),
            "text" -> Json.fromString("An array parameter")
          ))
        ))
      case Some("error_tool") =>
        IO.raiseError(new RuntimeException("Tool execution failed"))
      case Some(_) =>
        IO.raiseError(new RuntimeException(s"Unknown tool: ${toolName.getOrElse("")}"))
      case None =>
        IO.raiseError(new RuntimeException("Missing tool name"))
    }
  }
  
  override def healthCheck(): IO[Boolean] = IO.pure(healthResult)
  
  override def listTools(): IO[List[MCPTool]] = {
    if (!healthResult) {
      IO.raiseError(new RuntimeException("Failed to initialize MCP transport"))
    } else {
      IO.pure(tools)
    }
  }
}
