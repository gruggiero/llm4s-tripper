package io.github.llm4s.tripper.mcp

import io.circe._
import io.circe.generic.semiauto._

/**
 * MCP tool definition from server.
 * 
 * @param name The unique name of the tool
 * @param description Human-readable description of what the tool does
 * @param inputSchema JSON Schema defining the tool's input parameters
 */
case class MCPTool(
  name: String,
  description: String,
  inputSchema: Json
)

object MCPTool {
  implicit val encoder: Encoder[MCPTool] = deriveEncoder[MCPTool]
  implicit val decoder: Decoder[MCPTool] = deriveDecoder[MCPTool]
}

/**
 * MCP tool invocation request.
 * 
 * @param name The name of the tool to invoke
 * @param arguments The arguments to pass to the tool (JSON object)
 */
case class MCPToolInvocation(
  name: String,
  arguments: Json
)

object MCPToolInvocation {
  implicit val encoder: Encoder[MCPToolInvocation] = deriveEncoder[MCPToolInvocation]
  implicit val decoder: Decoder[MCPToolInvocation] = deriveDecoder[MCPToolInvocation]
}

/**
 * MCP tool result content.
 * 
 * @param `type` The type of content ("text", "image", "resource")
 * @param text Optional text content
 * @param data Optional binary data (base64 encoded)
 * @param mimeType Optional MIME type for the content
 */
case class MCPContent(
  `type`: String,
  text: Option[String] = None,
  data: Option[String] = None,
  mimeType: Option[String] = None
)

object MCPContent {
  implicit val encoder: Encoder[MCPContent] = deriveEncoder[MCPContent]
  implicit val decoder: Decoder[MCPContent] = deriveDecoder[MCPContent]
}

/**
 * MCP tool execution result.
 * 
 * @param content List of content items returned by the tool
 * @param isError Optional flag indicating if the tool execution resulted in an error
 * @param error Optional error message if isError is true
 */
case class MCPToolResult(
  content: List[MCPContent],
  isError: Option[Boolean] = None,
  error: Option[String] = None
)

object MCPToolResult {
  implicit val encoder: Encoder[MCPToolResult] = deriveEncoder[MCPToolResult]
  implicit val decoder: Decoder[MCPToolResult] = deriveDecoder[MCPToolResult]
}

/**
 * MCP request/response wrapper for JSON-RPC communication.
 * 
 * @param jsonrpc The JSON-RPC version (always "2.0")
 * @param id The request/response ID
 * @param method The method name (for requests)
 * @param params The method parameters (for requests)
 * @param result The result (for responses)
 * @param error The error (for error responses)
 */
case class MCPRequest(
  jsonrpc: String = "2.0",
  id: Option[String] = None,
  method: String,
  params: Option[Json] = None
)

object MCPRequest {
  implicit val encoder: Encoder[MCPRequest] = deriveEncoder[MCPRequest]
  implicit val decoder: Decoder[MCPRequest] = deriveDecoder[MCPRequest]
}

case class MCPResponse(
  jsonrpc: String = "2.0",
  id: Option[String] = None,
  result: Option[Json] = None,
  error: Option[MCPError] = None
)

object MCPResponse {
  implicit val encoder: Encoder[MCPResponse] = deriveEncoder[MCPResponse]
  implicit val decoder: Decoder[MCPResponse] = deriveDecoder[MCPResponse]
}

/**
 * MCP error information.
 * 
 * @param code The error code
 * @param message The error message
 * @param data Optional additional error data
 */
case class MCPError(
  code: Int,
  message: String,
  data: Option[Json] = None
)

object MCPError {
  implicit val encoder: Encoder[MCPError] = deriveEncoder[MCPError]
  implicit val decoder: Decoder[MCPError] = deriveDecoder[MCPError]
}

/**
 * MCP tool list response.
 * 
 * @param tools List of available tools
 */
case class MCPToolList(
  tools: List[MCPTool]
)

object MCPToolList {
  implicit val encoder: Encoder[MCPToolList] = deriveEncoder[MCPToolList]
  implicit val decoder: Decoder[MCPToolList] = deriveDecoder[MCPToolList]
}
