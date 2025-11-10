package io.github.llm4s.tripper.mcp

import io.circe.Json
import io.circe.syntax._
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers
import org.scalatest.EitherValues
import org.scalamock.scalatest.MockFactory

class MCPModelsSpec extends AnyFreeSpec with Matchers with EitherValues with MockFactory {

  "MCPTool" - {
    "should serialize to JSON correctly" in {
      val tool = MCPTool(
        name = "test_tool",
        description = "A test tool",
        inputSchema = io.circe.parser.parse("""{"type": "object", "properties": {"query": {"type": "string"}}}""").toOption.get
      )
      
      val json = tool.asJson
      json.hcursor.downField("name").as[String].toOption.get shouldBe "test_tool"
      json.hcursor.downField("description").as[String].toOption.get shouldBe "A test tool"
      json.hcursor.downField("inputSchema").as[Json].toOption.get shouldBe tool.inputSchema
    }

    "should deserialize from JSON correctly" in {
      val json = io.circe.parser.parse("""{
        "name": "search_tool",
        "description": "Search the web",
        "inputSchema": {
          "type": "object",
          "properties": {
            "query": {"type": "string"}
          },
          "required": ["query"]
        }
      }""").toOption.get
      
      val tool = json.as[MCPTool].toOption.get
      tool.name shouldBe "search_tool"
      tool.description shouldBe "Search the web"
      tool.inputSchema shouldBe json.hcursor.downField("inputSchema").as[Json].toOption.get
    }
  }

  "MCPToolInvocation" - {
    "should serialize tool invocation with arguments" in {
      val invocation = MCPToolInvocation(
        name = "search",
        arguments = io.circe.parser.parse("""{"query": "Paris restaurants", "limit": 5}""").toOption.get
      )
      
      val json = invocation.asJson
      json.hcursor.downField("name").as[String].toOption.get shouldBe "search"
      json.hcursor.downField("arguments").as[Json].toOption.get shouldBe invocation.arguments
    }

    "should handle empty arguments" in {
      val invocation = MCPToolInvocation(
        name = "ping",
        arguments = io.circe.parser.parse("{}").toOption.get
      )
      
      val json = invocation.asJson
      json.hcursor.downField("name").as[String].toOption.get shouldBe "ping"
      json.hcursor.downField("arguments").as[Json].toOption.get shouldBe invocation.arguments
    }
  }

  "MCPContent" - {
    "should serialize text content" in {
      val content = MCPContent(
        `type` = "text",
        text = Some("Search results"),
        data = None,
        mimeType = Some("text/plain")
      )
      
      val json = content.asJson
      json.hcursor.downField("type").as[String].toOption.get shouldBe "text"
      json.hcursor.downField("text").as[String].toOption.get shouldBe "Search results"
      json.hcursor.downField("mimeType").as[String].toOption.get shouldBe "text/plain"
    }

    "should serialize image content" in {
      val content = MCPContent(
        `type` = "image",
        text = None,
        data = Some("base64imagedata"),
        mimeType = Some("image/png")
      )
      
      val json = content.asJson
      json.hcursor.downField("type").as[String].toOption.get shouldBe "image"
      json.hcursor.downField("data").as[String].toOption.get shouldBe "base64imagedata"
      json.hcursor.downField("mimeType").as[String].toOption.get shouldBe "image/png"
    }

    "should deserialize content with all fields" in {
      val json = io.circe.parser.parse("""{
        "type": "resource",
        "text": "Resource content",
        "data": "binarydata",
        "mimeType": "application/pdf"
      }""").toOption.get
      
      val content = json.as[MCPContent].toOption.get
      content.`type` shouldBe "resource"
      content.text shouldBe Some("Resource content")
      content.data shouldBe Some("binarydata")
      content.mimeType shouldBe Some("application/pdf")
    }
  }

  "MCPToolResult" - {
    "should serialize successful result" in {
      val result = MCPToolResult(
        content = List(
          MCPContent("text", Some("Result 1"), None, None),
          MCPContent("text", Some("Result 2"), None, None)
        ),
        isError = Some(false),
        error = None
      )
      
      val json = result.asJson
      json.hcursor.downField("isError").as[Boolean].toOption.get shouldBe false
      json.hcursor.downField("content").as[List[Json]].toOption.get should have length 2
    }

    "should serialize error result" in {
      val result = MCPToolResult(
        content = List.empty,
        isError = Some(true),
        error = Some("Tool execution failed")
      )
      
      val json = result.asJson
      json.hcursor.downField("isError").as[Boolean].toOption.get shouldBe true
      json.hcursor.downField("error").as[String].toOption.get shouldBe "Tool execution failed"
    }

    "should handle result without error flag" in {
      val result = MCPToolResult(
        content = List(MCPContent("text", Some("Simple result"), None, None)),
        isError = None,
        error = None
      )
      
      val json = result.asJson
      json.hcursor.downField("content").as[List[Json]].toOption.get should have length 1
      json.hcursor.downField("isError").as[Option[Boolean]].toOption.get shouldBe None
    }
  }

  "MCPRequest" - {
    "should create valid JSON-RPC request" in {
      val request = MCPRequest(
        id = Some("123"),
        method = "tools/list",
        params = Some(io.circe.parser.parse("""{"includeDisabled": false}""").toOption.get)
      )
      
      val json = request.asJson
      json.hcursor.downField("jsonrpc").as[String].toOption.get shouldBe "2.0"
      json.hcursor.downField("id").as[String].toOption.get shouldBe "123"
      json.hcursor.downField("method").as[String].toOption.get shouldBe "tools/list"
      json.hcursor.downField("params").as[Json].toOption.get shouldBe request.params.get
    }

    "should handle request without ID" in {
      val request = MCPRequest(
        method = "tools/call",
        params = None
      )
      
      val json = request.asJson
      json.hcursor.downField("jsonrpc").as[String].toOption.get shouldBe "2.0"
      json.hcursor.downField("id").as[Option[String]].toOption.get shouldBe None
      json.hcursor.downField("method").as[String].toOption.get shouldBe "tools/call"
    }
  }

  "MCPResponse" - {
    "should serialize successful response" in {
      val response = MCPResponse(
        id = Some("123"),
        result = Some(io.circe.parser.parse("""{"tools": []}""").toOption.get),
        error = None
      )
      
      val json = response.asJson
      json.hcursor.downField("jsonrpc").as[String].toOption.get shouldBe "2.0"
      json.hcursor.downField("id").as[String].toOption.get shouldBe "123"
      json.hcursor.downField("result").as[Json].toOption.get shouldBe response.result.get
    }

    "should serialize error response" in {
      val error = MCPError(
        code = -32601,
        message = "Method not found",
        data = Some(io.circe.parser.parse("""{"method": "unknown_method"}""").toOption.get)
      )
      
      val response = MCPResponse(
        id = Some("123"),
        result = None,
        error = Some(error)
      )
      
      val json = response.asJson
      json.hcursor.downField("jsonrpc").as[String].toOption.get shouldBe "2.0"
      json.hcursor.downField("error").as[Json].toOption.get shouldBe error.asJson
    }
  }

  "MCPError" - {
    "should serialize error with code and message" in {
      val error = MCPError(
        code = -32602,
        message = "Invalid params",
        data = None
      )
      
      val json = error.asJson
      json.hcursor.downField("code").as[Int].toOption.get shouldBe -32602
      json.hcursor.downField("message").as[String].toOption.get shouldBe "Invalid params"
    }

    "should handle error with additional data" in {
      val error = MCPError(
        code = -32603,
        message = "Internal error",
        data = Some(io.circe.parser.parse("""{"details": "Database connection failed"}""").toOption.get)
      )
      
      val json = error.asJson
      json.hcursor.downField("code").as[Int].toOption.get shouldBe -32603
      json.hcursor.downField("message").as[String].toOption.get shouldBe "Internal error"
      json.hcursor.downField("data").as[Json].toOption.get shouldBe error.data.get
    }
  }

  "MCPToolList" - {
    "should serialize list of tools" in {
      val tools = List(
        MCPTool("tool1", "First tool", io.circe.parser.parse("""{"type": "object"}""").toOption.get),
        MCPTool("tool2", "Second tool", io.circe.parser.parse("""{"type": "object"}""").toOption.get)
      )
      
      val toolList = MCPToolList(tools)
      val json = toolList.asJson
      
      json.hcursor.downField("tools").as[List[MCPTool]].toOption.get should have length 2
      json.hcursor.downField("tools").as[List[MCPTool]].toOption.get.map(_.name) shouldBe List("tool1", "tool2")
    }

    "should handle empty tool list" in {
      val toolList = MCPToolList(List.empty)
      val json = toolList.asJson
      
      json.hcursor.downField("tools").as[List[MCPTool]].toOption.get shouldBe empty
    }
  }
}
