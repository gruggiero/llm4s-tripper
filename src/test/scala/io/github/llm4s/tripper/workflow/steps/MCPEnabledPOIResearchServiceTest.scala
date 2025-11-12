package io.github.llm4s.tripper.workflow.steps

import io.github.llm4s.tripper.domain.*
import org.scalamock.scalatest.MockFactory
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/**
 * Integration tests for MCP-enabled POI research service.
 * Tests the integration of MCP tools with POI research workflow.
 */
class MCPEnabledPOIResearchServiceTest extends AnyFunSuite with Matchers with MockFactory {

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

  test("should build MCP-enabled research prompt with tool guidance") {
    // Act
    val prompt = POIResearchPrompt.buildMCPEnabledPrompt(testPOI, testTravelers)

    // Assert
    prompt should include("Eiffel Tower")
    prompt should include("Paris, France")
    prompt should include("brave_web_search")
    prompt should include("wikipedia")
    prompt should include("fetch")
    prompt should include("google_maps")
    prompt should include("Use your tools to gather real-time")
    prompt should include("Please begin your research by using the appropriate tools")
  }

  test("should get MCP-enabled researcher system message") {
    // Act
    val systemMessage = POIResearchPrompt.getMCPEnabledResearcherSystemMessage

    // Assert
    systemMessage should include("access to powerful real-time research tools")
    systemMessage should include("web search, Wikipedia, Google Maps")
    systemMessage should include("current data")
    systemMessage should include("Cross-reference multiple sources for accuracy")
  }

  test("should differentiate between regular and MCP-enabled prompts") {
    // Act
    val regularPrompt = POIResearchPrompt.buildPrompt(testPOI, testTravelers)
    val mcpPrompt = POIResearchPrompt.buildMCPEnabledPrompt(testPOI, testTravelers)

    // Assert
    regularPrompt should not include("brave_web_search")
    regularPrompt should not include("Use your tools to gather")

    mcpPrompt should include("brave_web_search")
    mcpPrompt should include("Use your tools to gather")
    mcpPrompt should include("real-time")
  }

  test("should differentiate between regular and MCP-enabled system messages") {
    // Act
    val regularSystemMessage = POIResearchPrompt.getResearcherSystemMessage
    val mcpSystemMessage = POIResearchPrompt.getMCPEnabledResearcherSystemMessage

    // Assert
    regularSystemMessage should not include("real-time research tools")
    regularSystemMessage should not include("web search, Wikipedia, Google Maps")

    mcpSystemMessage should include("real-time research tools")
    mcpSystemMessage should include("web search, Wikipedia, Google Maps")
    mcpSystemMessage should include("current data")
  }

  test("should handle empty traveler list in MCP-enabled prompt") {
    // Arrange
    val emptyTravelers = List.empty[Traveler]

    // Act
    val prompt = POIResearchPrompt.buildMCPEnabledPrompt(testPOI, emptyTravelers)

    // Assert
    prompt should include("Eiffel Tower")
    prompt should include("brave_web_search")
    prompt should include("No specific traveler information provided")
  }

  test("should handle POI without estimated duration in MCP-enabled prompt") {
    // Arrange
    val poiWithoutDuration = testPOI.copy(estimatedDuration = None)

    // Act
    val prompt = POIResearchPrompt.buildMCPEnabledPrompt(poiWithoutDuration, testTravelers)

    // Assert
    prompt should include("Eiffel Tower")
    prompt should include("brave_web_search")
    prompt should not include("Estimated Duration:")
  }
}
