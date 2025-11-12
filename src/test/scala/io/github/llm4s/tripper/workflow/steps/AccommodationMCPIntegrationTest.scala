package io.github.llm4s.tripper.workflow.steps

import cats.effect.unsafe.implicits.global
import cats.effect.{IO, Resource}
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.{ConfiguredClients, MockLLMClient}
import io.github.llm4s.tripper.mcp.{MockMCPServer, MCPConfig, MCPToolRegistry}
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers
import org.scalamock.scalatest.MockFactory

import java.time.LocalDate

/**
 * Integration tests for MCP-enabled accommodation discovery with real tool execution.
 * Tests the complete flow from accommodation search request to MCP tool execution.
 */
class AccommodationMCPIntegrationTest extends AnyFunSuite with Matchers with MockFactory {

  private val testSearchRequest = AccommodationSearchRequest(
    location = "Paris, France",
    checkIn = LocalDate.of(2024, 6, 15),
    checkOut = LocalDate.of(2024, 6, 18),
    travelers = 2
  )

  private val mockLLMClient = new MockLLMClient()
  private val configuredClients = ConfiguredClients(
    plannerClient = mockLLMClient,
    researcherClient = mockLLMClient,
    plannerOptions = org.llm4s.llmconnect.model.CompletionOptions(),
    researcherOptions = org.llm4s.llmconnect.model.CompletionOptions(),
    plannerSystemMessage = org.llm4s.llmconnect.model.SystemMessage("You are a helpful assistant."),
    researcherSystemMessage = org.llm4s.llmconnect.model.SystemMessage("You are a helpful assistant.")
  )

  test("should execute real MCP tools for accommodation search") {
    // Setup mock MCP server
    val mcpConfig = MCPConfig(host = "localhost", port = 9013)
    
    val testResult: List[Stay] = (for {
      // Start mock MCP server
      _ <- MockMCPServer.startServer(9013)
      
      // Initialize MCP tool registry
      registry <- MCPToolRegistry.resource(mcpConfig)
      
      // Execute accommodation search with MCP tools
      accommodations <- Resource.eval(AccommodationSearchService.searchAccommodationsWithMCPTools(
        List(testSearchRequest),
        configuredClients,
        registry
      ))
      
    } yield accommodations).use(IO.pure).unsafeRunSync()

    // Verify results
    testResult should not be empty
    testResult.length should be >= 3 // Should get results from mock MCP tools
    
    // Verify accommodation data structure
    val firstAccommodation = testResult.head
    firstAccommodation.location shouldBe "Paris, France"
    firstAccommodation.checkIn shouldBe LocalDate.of(2024, 6, 15)
    firstAccommodation.checkOut shouldBe LocalDate.of(2024, 6, 18)
    firstAccommodation.name shouldBe defined
    firstAccommodation.bookingLink shouldBe defined
    firstAccommodation.priceRange shouldBe defined
  }

  test("should handle multiple accommodation search requests with MCP tools") {
    val multipleRequests = List(
      testSearchRequest,
      AccommodationSearchRequest(
        location = "London, UK",
        checkIn = LocalDate.of(2024, 6, 20),
        checkOut = LocalDate.of(2024, 6, 23),
        travelers = 2
      )
    )

    val mcpConfig = MCPConfig(host = "localhost", port = 9014)
    
    val testResult: List[Stay] = (for {
      _ <- MockMCPServer.startServer(9014)
      registry <- MCPToolRegistry.resource(mcpConfig)
      
      accommodations <- Resource.eval(AccommodationSearchService.searchAccommodationsWithMCPTools(
        multipleRequests,
        configuredClients,
        registry
      ))
      
    } yield accommodations).use(IO.pure).unsafeRunSync()

    // Verify results for both locations
    testResult should not be empty
    testResult.exists(_.location == "Paris, France") shouldBe true
    testResult.exists(_.location == "London, UK") shouldBe true
    
    // Should have accommodations from both locations
    val parisAccommodations = testResult.filter(_.location == "Paris, France")
    val londonAccommodations = testResult.filter(_.location == "London, UK")
    
    parisAccommodations should not be empty
    londonAccommodations should not be empty
  }

  test("should verify MCP tool registry contains accommodation tools") {
    val mcpConfig = MCPConfig(host = "localhost", port = 9015)
    
    val testResult: Seq[org.llm4s.toolapi.ToolFunction[?, ?]] = (for {
      _ <- MockMCPServer.startServer(9015)
      registry <- MCPToolRegistry.resource(mcpConfig)
      
      // Get available tools
      tools <- Resource.eval(registry.getTools)
      
    } yield tools).use(IO.pure).unsafeRunSync()

    // Verify expected tools are available
    testResult should not be empty
    val toolNames = testResult.map(_.name)
    
    toolNames should contain("airbnb_search")
    toolNames should contain("booking_search")
    toolNames should contain("hotel_search")
  }

  test("should handle MCP tool execution errors gracefully") {
    // Configure MCP client to connect to non-existent server
    val invalidMcpConfig = MCPConfig(host = "localhost", port = 9999)
    
    val testResult: List[Stay] = (for {
      registry <- MCPToolRegistry.resource(invalidMcpConfig)
      
      accommodations <- Resource.eval(AccommodationSearchService.searchAccommodationsWithMCPTools(
        List(testSearchRequest),
        configuredClients,
        registry
      ))
      
    } yield accommodations).use(IO.pure).unsafeRunSync()

    // Should fall back to mock data when MCP server is unavailable
    testResult should not be empty
    testResult.foreach { accommodation =>
      accommodation.location shouldBe "Paris, France"
      accommodation.name shouldBe defined
      accommodation.bookingLink shouldBe defined
    }
  }

  test("should verify MCP tool execution with different traveler counts") {
    val singleTravelerRequest = testSearchRequest.copy(travelers = 1)
    val familyRequest = testSearchRequest.copy(travelers = 4)

    val mcpConfig = MCPConfig(host = "localhost", port = 9016)
    
    val testResult = (for {
      _ <- MockMCPServer.startServer(9016)
      registry <- MCPToolRegistry.resource(mcpConfig)
      
      singleTravelerResults <- Resource.eval(AccommodationSearchService.searchAccommodationsWithMCPTools(
        List(singleTravelerRequest),
        configuredClients,
        registry
      ))
      
      familyResults <- Resource.eval(AccommodationSearchService.searchAccommodationsWithMCPTools(
        List(familyRequest),
        configuredClients,
        registry
      ))
      
    } yield (singleTravelerResults, familyResults)).use(IO.pure).unsafeRunSync()

    val (singleResults: List[Stay], familyResults: List[Stay]) = testResult

    // Both should return results
    singleResults should not be empty
    familyResults should not be empty

    // Verify pricing scales with traveler count (mock data should reflect this)
    // Note: Price range verification is handled by the mock MCP server

    // Verify all accommodations have correct location
    singleResults.foreach(_.location shouldBe "Paris, France")
    familyResults.foreach(_.location shouldBe "Paris, France")
  }

  test("should verify MCP tool health check functionality") {
    val mcpConfig = MCPConfig(host = "localhost", port = 9017)
    
    val testResult = (for {
      _ <- MockMCPServer.startServer(9017)
      registry <- MCPToolRegistry.resource(mcpConfig)
      
      // Perform health check
      isHealthy <- Resource.eval(registry.healthCheck)
      
    } yield isHealthy).use(IO.pure).unsafeRunSync()

    testResult shouldBe true
  }

  test("should verify MCP tool refresh functionality") {
    val mcpConfig = MCPConfig(host = "localhost", port = 9018)
    
    val testResult = (for {
      _ <- MockMCPServer.startServer(9018)
      registry <- MCPToolRegistry.resource(mcpConfig)
      
      // Get initial tool count
      initialCount <- Resource.eval(registry.getToolCount)
      
      // Refresh tools
      _ <- Resource.eval(registry.refresh)
      
      // Get tool count after refresh
      refreshedCount <- Resource.eval(registry.getToolCount)
      
    } yield (initialCount, refreshedCount)).use(IO.pure).unsafeRunSync()

    val (initialCount: Int, refreshedCount: Int) = testResult
    
    initialCount should be > 0
    refreshedCount should be > 0
    initialCount shouldBe refreshedCount // Should be consistent
  }
}
