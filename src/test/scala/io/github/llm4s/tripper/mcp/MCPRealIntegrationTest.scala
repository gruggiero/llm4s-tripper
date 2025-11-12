package io.github.llm4s.tripper.mcp

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/**
 * Integration test to verify real MCP Gateway integration.
 * This test connects to the actual MCP Gateway at localhost:9011
 * and verifies that the transport abstraction works end-to-end.
 */
class MCPRealIntegrationTest extends AnyFunSuite with Matchers {

  // Only run if MCP Gateway is available
  val mcpGatewayAvailable: Boolean = {
    try {
      val config = MCPConfig.default
      val healthCheck = org.http4s.ember.client.EmberClientBuilder
        .default[IO]
        .build
        .use { client =>
          val uri = org.http4s.Uri.unsafeFromString(s"${config.baseUrl}/health")
          client.get(uri) { response =>
            IO.pure(response.status.isSuccess)
          }
        }
      healthCheck.unsafeRunSync()
    } catch {
      case _: Exception => false
    }
  }

  test("Real MCP Gateway - should list tools via transport abstraction") {
    assume(mcpGatewayAvailable, "MCP Gateway not available at localhost:9011")
    
    // Use JSON-RPC transport for now as SSE might not be fully working
    val jsonRpcConfig = MCPConfig.default.copy(transportType = "json-rpc")
    
    val result = MCPToolRegistry.resource(jsonRpcConfig).use { registry =>
      for {
        _ <- registry.initialize
        tools <- registry.getTools
      } yield tools
    }.unsafeRunSync()
    
    // Verify we got tools from the real gateway
    result should not be empty
    println(s"✅ Retrieved ${result.length} tools from real MCP Gateway:")
    result.foreach(tool => println(s"   - ${tool.name}: ${tool.description}"))
  }

  test("Real MCP Gateway - should execute tool via transport abstraction") {
    assume(mcpGatewayAvailable, "MCP Gateway not available at localhost:9011")
    
    // Use JSON-RPC transport for now as SSE might not be fully working
    val jsonRpcConfig = MCPConfig.default.copy(transportType = "json-rpc")
    
    val result = MCPToolRegistry.resource(jsonRpcConfig).use { registry =>
      for {
        _ <- registry.initialize
        tools <- registry.getTools
        pingTool = tools.find(_.name == "ping")
        _ <- IO.fromOption(pingTool)(new RuntimeException("ping tool not found"))
        // Execute the ping tool
        toolResult = pingTool.get.execute(ujson.Obj())
      } yield toolResult
    }.unsafeRunSync()
    
    // Verify tool execution succeeded
    result.isRight shouldBe true
    result.foreach(r => println(s"✅ Tool execution result: $r"))
  }

  test("Real MCP Gateway - should use correct transport type") {
    assume(mcpGatewayAvailable, "MCP Gateway not available at localhost:9011")
    
    val config = MCPConfig.default
    
    // Verify default config uses SSE transport for real gateway
    config.transportType shouldBe "sse"
    config.port shouldBe 9011
    
    println(s"✅ Default config uses ${config.transportType} transport on port ${config.port}")
  }

  test("Real MCP Gateway - should handle search tool with real data") {
    assume(mcpGatewayAvailable, "MCP Gateway not available at localhost:9011")
    
    // Use JSON-RPC transport for now as SSE might not be fully working
    val jsonRpcConfig = MCPConfig.default.copy(transportType = "json-rpc")
    
    val result = MCPToolRegistry.resource(jsonRpcConfig).use { registry =>
      for {
        _ <- registry.initialize
        tools <- registry.getTools
        searchTool = tools.find(_.name == "search")
        _ <- IO.fromOption(searchTool)(new RuntimeException("search tool not found"))
        // Execute search with test query
        toolResult = searchTool.get.execute(ujson.Obj(
          "query" -> ujson.Str("test accommodation search"),
          "limit" -> ujson.Num(5)
        ))
      } yield toolResult
    }.unsafeRunSync()
    
    // Verify search execution
    result.isRight shouldBe true
    result.fold(
      e => println(s"❌ Search tool error: $e"),
      r => println(s"✅ Search tool success: ${r.toString.take(100)}...")
    )
  }

  test("Environment configuration - should use real MCP when USE_REAL_MCP=true") {
    // Set environment variable
    System.setProperty("USE_REAL_MCP", "true")
    System.setProperty("TRIPPER_ENV", "development")
    
    val config = MCPConfig.fromEnvironment
    
    // Should use default (real MCP Gateway) config
    config.port shouldBe 9011
    config.transportType shouldBe "sse"
    
    println(s"✅ Environment config correctly uses real MCP Gateway")
    
    // Clean up
    System.clearProperty("USE_REAL_MCP")
    System.clearProperty("TRIPPER_ENV")
  }
}
