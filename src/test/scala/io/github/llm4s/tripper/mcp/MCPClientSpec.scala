package io.github.llm4s.tripper.mcp

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import io.circe.parser._
import io.circe.syntax._
import org.http4s._
import org.http4s.client.Client
import org.http4s.circe._
import org.http4s.circe.CirceEntityDecoder.circeEntityDecoder
import org.http4s.dsl.io._
import org.http4s.implicits._
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers
import org.scalatest.EitherValues
import scala.concurrent.duration._

class MCPClientSpec extends AnyFreeSpec with Matchers with EitherValues {

  val testConfig: MCPConfig = MCPConfig.test
  
  def createTestClient(response: MCPResponse, healthy: Boolean = true): Client[IO] = {
    val routes = HttpRoutes.of[IO] {
      case req @ POST -> Root / "mcp" =>
        req.as[MCPRequest].flatMap { _ =>
          println(s"Test route returning response: $response")
          Ok(response.asJson)
        }.handleErrorWith { error =>
          println(s"Test route error: ${error.getMessage}")
          println(s"Test route error type: ${error.getClass.getName}")
          error.printStackTrace()
          IO.raiseError(error)
        }
      case GET -> Root / "health" =>
        if (healthy) Ok() else InternalServerError()
    }
    Client.fromHttpApp(routes.orNotFound)
  }
  
  def createErrorClient(error: Throwable): Client[IO] = {
    val routes = HttpRoutes.of[IO] {
      case POST -> Root / "mcp" =>
        IO.raiseError(error)
    }
    Client.fromHttpApp(routes.orNotFound)
  }
  
  "MCPClient" - {
    
    "listTools" - {
      "should successfully list available tools" in {
        val mockResponse = MCPResponse(
          id = Some("1"),
          result = Some(MCPToolList(List(
            MCPTool(
              name = "search",
              description = "Search the web",
              inputSchema = parse("""{"type": "object", "properties": {"query": {"type": "string"}}}""").toOption.get
            ),
            MCPTool(
              name = "fetch",
              description = "Fetch a URL",
              inputSchema = parse("""{"type": "object", "properties": {"url": {"type": "string"}}}""").toOption.get
            )
          )).asJson),
          error = None
        )
        
        val testClient = createTestClient(mockResponse)
        val mcpClient = new MCPClient(testClient, testConfig)
        
        val result = mcpClient.listTools.unsafeRunSync()
        
        result should have length 2
        result.head.name shouldBe "search"
        result.head.description shouldBe "Search the web"
        result(1).name shouldBe "fetch"
        result(1).description shouldBe "Fetch a URL"
      }

      "should handle empty tool list" in {
        val mockResponse = MCPResponse(
          id = Some("1"),
          result = Some(MCPToolList(List.empty).asJson),
          error = None
        )
        
        val testClient = createTestClient(mockResponse)
        val mcpClient = new MCPClient(testClient, testConfig)
        
        val result = mcpClient.listTools.unsafeRunSync()
        
        result shouldBe empty
      }

      "should handle server error response" in {
        val mockResponse = MCPResponse(
          id = Some("1"),
          result = None,
          error = Some(MCPError(-32601, "Method not found", None))
        )
        
        val testClient = createTestClient(mockResponse)
        val mcpClient = new MCPClient(testClient, testConfig)
        
        assertThrows[MCPClientError] {
          mcpClient.listTools.unsafeRunSync()
        }
      }
    }

    "invokeTool" - {
      "should successfully invoke a tool with arguments" in {
        val expectedArguments = parse("""{"query": "Paris restaurants", "limit": 5}""").toOption.get
        val mockResult = MCPToolResult(
          content = List(
            MCPContent("text", Some("Restaurant 1: French cuisine"), None, None),
            MCPContent("text", Some("Restaurant 2: Italian cuisine"), None, None)
          ),
          isError = Some(false),
          error = None
        )
        
        val mockResponse = MCPResponse(
          id = Some("2"),
          result = Some(mockResult.asJson),
          error = None
        )
        
        val testClient = createTestClient(mockResponse)
        val mcpClient = new MCPClient(testClient, testConfig)
        
        val result = mcpClient.invokeTool("search", expectedArguments).unsafeRunSync()
        
        result.content should have length 2
        result.content.head.text shouldBe Some("Restaurant 1: French cuisine")
        result.content(1).text shouldBe Some("Restaurant 2: Italian cuisine")
        result.isError shouldBe Some(false)
      }

      "should handle tool invocation with empty arguments" in {
        val emptyArguments = parse("{}").toOption.get
        val mockResult = MCPToolResult(
          content = List(MCPContent("text", Some("Pong"), None, None)),
          isError = Some(false),
          error = None
        )
        
        val mockResponse = MCPResponse(
          id = Some("3"),
          result = Some(mockResult.asJson),
          error = None
        )
        
        val testClient = createTestClient(mockResponse)
        val mcpClient = new MCPClient(testClient, testConfig)
        
        val result = mcpClient.invokeTool("ping", emptyArguments).unsafeRunSync()
        
        result.content should have length 1
        result.content.head.text shouldBe Some("Pong")
      }

      "should handle tool execution error" in {
        val mockResponse = MCPResponse(
          id = Some("4"),
          result = None,
          error = Some(MCPError(-32602, "Invalid params", Some(parse("""{"param": "query"}""").toOption.get)))
        )
        
        val testClient = createTestClient(mockResponse)
        val mcpClient = new MCPClient(testClient, testConfig)
        
        assertThrows[MCPClientError] {
          mcpClient.invokeTool("search", parse("""{}""").toOption.get).unsafeRunSync()
        }
      }

      "should handle tool returning error result" in {
        val mockResult = MCPToolResult(
          content = List.empty,
          isError = Some(true),
          error = Some("API key invalid")
        )
        
        val mockResponse = MCPResponse(
          id = Some("5"),
          result = Some(mockResult.asJson),
          error = None
        )
        
        val testClient = createTestClient(mockResponse)
        val mcpClient = new MCPClient(testClient, testConfig)
        
        val result = mcpClient.invokeTool("search", parse("""{"query": "test"}""").toOption.get).unsafeRunSync()
        
        result.content shouldBe empty
        result.isError shouldBe Some(true)
        result.error shouldBe Some("API key invalid")
      }
    }

    "healthCheck" - {
      "should return true when server is healthy" in {
        val mockResponse = MCPResponse(
          id = Some("6"),
          result = Some(MCPToolList(List(
            MCPTool("ping", "Ping tool", parse("""{"type": "object"}""").toOption.get)
          )).asJson),
          error = None
        )
        
        val testClient = createTestClient(mockResponse)
        val mcpClient = new MCPClient(testClient, testConfig)
        
        val result = mcpClient.healthCheck.unsafeRunSync()
        
        result shouldBe true
      }

      "should return false when server is unhealthy" in {
        val mockResponse = MCPResponse(
          id = Some("6"),
          result = Some(MCPToolList(List(
            MCPTool("ping", "Ping tool", parse("""{"type": "object"}""").toOption.get)
          )).asJson),
          error = None
        )
        
        val testClient = createTestClient(mockResponse, healthy = false)
        val mcpClient = new MCPClient(testClient, testConfig)
        
        val result = mcpClient.healthCheck.unsafeRunSync()
        
        result shouldBe false
      }

      "should return false on timeout" in {
        val testClient = createErrorClient(new RuntimeException("Timeout"))
        val timeoutConfig = testConfig.copy(timeout = 100.millis)
        val mcpClient = new MCPClient(testClient, timeoutConfig)
        
        val result = mcpClient.healthCheck.unsafeRunSync()
        
        result shouldBe false
      }
    }

    "error handling" - {
      "should handle timeout" in {
        val testClient = createErrorClient(new RuntimeException("Timeout"))
        val timeoutConfig = testConfig.copy(timeout = 100.millis)
        val mcpClient = new MCPClient(testClient, timeoutConfig)
        
        assertThrows[MCPClientError] {
          mcpClient.listTools.unsafeRunSync()
        }
      }
    }

    "request formatting" - {
      "should send correct JSON-RPC request format" in {
        val mockResponse = MCPResponse(
          id = Some("9"),
          result = Some(MCPToolList(List.empty).asJson),
          error = None
        )
        
        val testClient = createTestClient(mockResponse)
        val mcpClient = new MCPClient(testClient, testConfig)
        
        mcpClient.listTools.unsafeRunSync()
        
        // If we get here without exceptions, the request format was correct
        succeed
      }
    }
  }

  "MCPClient companion object" - {
    "should create client with custom config" in {
      val testClient = createTestClient(MCPResponse())
      val client = MCPClient.create(testClient, testConfig)
      
      client shouldBe a[MCPClient]
    }

    "should create client with host and port" in {
      val testClient = createTestClient(MCPResponse())
      val client = MCPClient.create(testClient, "example.com", 8080)
      
      client shouldBe a[MCPClient]
    }
  }
}
