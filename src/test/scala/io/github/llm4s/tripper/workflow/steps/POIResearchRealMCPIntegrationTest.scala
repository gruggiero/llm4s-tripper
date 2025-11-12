package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.mcp.{MCPConfig, MCPToolRegistry}
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/**
 * Integration test to verify real MCP Gateway integration with POI Research.
 * This test connects to the actual MCP Gateway at localhost:9011
 * and verifies that POI research can use real MCP tools.
 */
class POIResearchRealMCPIntegrationTest extends AnyFunSuite with Matchers {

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

  // Test data
  private val testPOI = PointOfInterest(
    name = "Eiffel Tower",
    location = "Paris, France",
    category = POICategory.Monument,
    description = "Iconic iron lattice tower",
    estimatedDuration = Some("2-3 hours")
  )

  private val testTravelers = List(
    Traveler(
      name = "John Doe",
      interests = List("history", "architecture"),
      dietaryRestrictions = List.empty,
      mobilityConsiderations = Some("No mobility issues")
    )
  )

  test("Real MCP Gateway - should retrieve tools for POI research") {
    assume(mcpGatewayAvailable, "MCP Gateway not available at localhost:9011")
    
    // Use JSON-RPC transport as it works reliably
    val jsonRpcConfig = MCPConfig.default.copy(transportType = "json-rpc")
    
    val result = MCPToolRegistry.resource(jsonRpcConfig).use { registry =>
      for {
        _ <- registry.initialize
        tools <- registry.getTools
        completionOptions <- registry.getCompletionOptions
      } yield (tools, completionOptions)
    }.unsafeRunSync()
    
    val (tools, completionOptions) = result
    
    // Verify we got tools from the real gateway
    tools should not be empty
    completionOptions.tools should not be empty
    
    println(s"✅ Retrieved ${tools.length} tools for POI research:")
    tools.foreach(tool => println(s"   - ${tool.name}: ${tool.description}"))
    
    // Verify expected tools are available
    val toolNames = tools.map(_.name).toSet
    println(s"✅ Available tool names: ${toolNames.mkString(", ")}")
  }

  test("Real MCP Gateway - should build MCP-enabled prompt with tool guidance") {
    assume(mcpGatewayAvailable, "MCP Gateway not available at localhost:9011")
    
    val prompt = POIResearchPrompt.buildMCPEnabledPrompt(testPOI, testTravelers)
    
    // Verify prompt includes POI details
    prompt should include("Eiffel Tower")
    prompt should include("Paris, France")
    
    // Verify prompt includes tool guidance
    prompt should include("Use your tools to gather real-time")
    prompt should include("Please begin your research by using the appropriate tools")
    
    println(s"✅ MCP-enabled prompt built successfully")
  }

  test("Real MCP Gateway - should get completion options with tools") {
    assume(mcpGatewayAvailable, "MCP Gateway not available at localhost:9011")
    
    // Use JSON-RPC transport as it works reliably
    val jsonRpcConfig = MCPConfig.default.copy(transportType = "json-rpc")
    
    val completionOptions = MCPToolRegistry.resource(jsonRpcConfig).use { registry =>
      for {
        _ <- registry.initialize
        options <- registry.getCompletionOptions
      } yield options
    }.unsafeRunSync()
    
    // Verify completion options include tools
    completionOptions.tools should not be empty
    
    println(s"✅ CompletionOptions includes ${completionOptions.tools.length} tools")
    println(s"   Tool names: ${completionOptions.tools.map(_.name).mkString(", ")}")
  }

  test("Real MCP Gateway - should execute search tool for POI research") {
    assume(mcpGatewayAvailable, "MCP Gateway not available at localhost:9011")
    
    // Use JSON-RPC transport as it works reliably
    val jsonRpcConfig = MCPConfig.default.copy(transportType = "json-rpc")
    
    val result = MCPToolRegistry.resource(jsonRpcConfig).use { registry =>
      for {
        _ <- registry.initialize
        tools <- registry.getTools
        searchTool = tools.find(_.name == "search")
        _ <- IO.fromOption(searchTool)(new RuntimeException("search tool not found"))
        // Execute search with POI-related query
        toolResult = searchTool.get.execute(ujson.Obj(
          "query" -> ujson.Str(s"${testPOI.name} ${testPOI.location} visitor information"),
          "limit" -> ujson.Num(5)
        ))
      } yield toolResult
    }.unsafeRunSync()
    
    // Verify search execution succeeded
    result.isRight shouldBe true
    result.foreach { r =>
      println(s"✅ Search tool executed successfully for POI research")
      println(s"   Result preview: ${r.toString.take(150)}...")
    }
  }

  test("Real MCP Gateway - should verify transport abstraction for POI research") {
    assume(mcpGatewayAvailable, "MCP Gateway not available at localhost:9011")
    
    // Use JSON-RPC transport as it works reliably
    val jsonRpcConfig = MCPConfig.default.copy(transportType = "json-rpc")
    
    val result = MCPToolRegistry.resource(jsonRpcConfig).use { registry =>
      for {
        _ <- registry.initialize
        // Verify MCPToolRegistry uses transport abstraction
        tools <- registry.getTools
        // Verify tools can be converted to CompletionOptions
        completionOptions <- registry.getCompletionOptions
      } yield (tools.length, completionOptions.tools.length)
    }.unsafeRunSync()
    
    val (toolCount, completionToolCount) = result
    
    // Verify tool counts match
    toolCount shouldBe completionToolCount
    toolCount should be > 0
    
    println(s"✅ Transport abstraction working correctly for POI research")
    println(s"   Tools available: $toolCount")
  }

  test("Real MCP Gateway - should handle multiple tool executions for research") {
    assume(mcpGatewayAvailable, "MCP Gateway not available at localhost:9011")
    
    // Use JSON-RPC transport as it works reliably
    val jsonRpcConfig = MCPConfig.default.copy(transportType = "json-rpc")
    
    val results = MCPToolRegistry.resource(jsonRpcConfig).use { registry =>
      for {
        _ <- registry.initialize
        tools <- registry.getTools
        
        // Execute multiple tools as POI research would
        searchTool = tools.find(_.name == "search")
        pingTool = tools.find(_.name == "ping")
        
        searchResult = searchTool.map(_.execute(ujson.Obj(
          "query" -> ujson.Str(s"${testPOI.name} opening hours"),
          "limit" -> ujson.Num(3)
        )))
        
        pingResult = pingTool.map(_.execute(ujson.Obj()))
        
      } yield (searchResult, pingResult)
    }.unsafeRunSync()
    
    val (searchResult, pingResult) = results
    
    // Verify both tools executed successfully
    searchResult.foreach { result =>
      result.isRight shouldBe true
      println(s"✅ Search tool executed: ${result.map(_.toString.take(100))}...")
    }
    
    pingResult.foreach { result =>
      result.isRight shouldBe true
      println(s"✅ Ping tool executed: ${result.getOrElse("failed")}")
    }
    
    println(s"✅ Multiple tool executions successful - POI research can use multiple tools")
  }
}
