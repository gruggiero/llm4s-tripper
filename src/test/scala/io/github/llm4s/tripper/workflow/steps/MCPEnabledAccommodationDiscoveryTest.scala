package io.github.llm4s.tripper.workflow.steps

import cats.effect.unsafe.implicits.global
import io.github.llm4s.tripper.domain.*
import org.scalamock.scalatest.MockFactory
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import java.time.LocalDate

/**
 * Integration tests for MCP-enabled accommodation discovery.
 * Tests the integration of MCP tools with accommodation discovery workflow.
 */
class MCPEnabledAccommodationDiscoveryTest extends AnyFunSuite with Matchers with MockFactory {

  // Test data
  private val testSearchRequest = AccommodationSearchRequest(
    location = "Paris, France",
    checkIn = LocalDate.of(2024, 6, 15),
    checkOut = LocalDate.of(2024, 6, 18),
    travelers = 2
  )

  private val testSearchRequests = List(
    testSearchRequest,
    AccommodationSearchRequest(
      location = "London, UK",
      checkIn = LocalDate.of(2024, 6, 20),
      checkOut = LocalDate.of(2024, 6, 23),
      travelers = 2
    )
  )

  test("should build accommodation search prompt with tool guidance") {
    // Act
    val prompt = AccommodationSearchPrompt.buildAccommodationSearchPrompt(testSearchRequest)

    // Assert
    prompt should include("Paris, France")
    prompt should include("2024-06-15")
    prompt should include("2024-06-18")
    prompt should include("2 traveler(s)")
    prompt should include("airbnb_search")
    prompt should include("booking_search")
    prompt should include("hotel_search")
    prompt should include("accommodation_fetch")
    prompt should include("Use your tools to search")
  }

  test("should build MCP-enabled accommodation search prompt with enhanced tool guidance") {
    // Act
    val prompt = AccommodationSearchPrompt.buildMCPEnabledAccommodationSearchPrompt(testSearchRequest)

    // Assert
    prompt should include("Paris, France")
    prompt should include("2024-06-15")
    prompt should include("2024-06-18")
    prompt should include("2 traveler(s)")
    prompt should include("MCP booking tools")
    prompt should include("airbnb_search")
    prompt should include("booking_search")
    prompt should include("hotel_search")
    prompt should include("accommodation_fetch")
    prompt should include("MCP-enhanced search")
    prompt should include("real-time availability")
  }

  test("should get accommodation searcher system message") {
    // Act
    val systemMessage = AccommodationSearchPrompt.getAccommodationSearcherSystemMessage

    // Assert
    systemMessage should include("expert accommodation search specialist")
    systemMessage should include("real-time booking tools")
    systemMessage should include("Airbnb")
    systemMessage should include("booking platforms")
    systemMessage should include("current data")
  }

  test("should get MCP-enabled accommodation searcher system message") {
    // Act
    val systemMessage = AccommodationSearchPrompt.getMCPEnabledAccommodationSearcherSystemMessage

    // Assert
    systemMessage should include("expert accommodation search specialist")
    systemMessage should include("powerful real-time MCP booking tools")
    systemMessage should include("Model Context Protocol")
    systemMessage should include("Airbnb")
    systemMessage should include("booking platforms")
    systemMessage should include("MCP-powered")
  }

  test("should differentiate between regular and MCP-enabled accommodation prompts") {
    // Act
    val regularPrompt = AccommodationSearchPrompt.buildAccommodationSearchPrompt(testSearchRequest)
    val mcpPrompt = AccommodationSearchPrompt.buildMCPEnabledAccommodationSearchPrompt(testSearchRequest)

    // Assert
    regularPrompt should not include("MCP booking tools")
    regularPrompt should not include("Model Context Protocol")
    regularPrompt should not include("MCP-enhanced")

    mcpPrompt should include("MCP booking tools")
    mcpPrompt should include("Model Context Protocol")
    mcpPrompt should include("MCP-enhanced")
    mcpPrompt should include("real-time availability")
  }

  test("should differentiate between regular and MCP-enabled system messages") {
    // Act
    val regularSystemMessage = AccommodationSearchPrompt.getAccommodationSearcherSystemMessage
    val mcpSystemMessage = AccommodationSearchPrompt.getMCPEnabledAccommodationSearcherSystemMessage

    // Assert
    regularSystemMessage should not include("MCP booking tools")
    regularSystemMessage should not include("Model Context Protocol")
    regularSystemMessage should not include("MCP-powered")

    mcpSystemMessage should include("MCP booking tools")
    mcpSystemMessage should include("Model Context Protocol")
    mcpSystemMessage should include("MCP-powered")
  }

  test("should handle accommodation search prompt with single traveler") {
    // Arrange
    val singleTravelerRequest = testSearchRequest.copy(travelers = 1)

    // Act
    val prompt = AccommodationSearchPrompt.buildAccommodationSearchPrompt(singleTravelerRequest)

    // Assert
    prompt should include("1 traveler")
    prompt should include("Suitable for 1 traveler")
  }

  test("should handle accommodation search prompt with multiple travelers") {
    // Arrange
    val familyRequest = testSearchRequest.copy(travelers = 4)

    // Act
    val prompt = AccommodationSearchPrompt.buildAccommodationSearchPrompt(familyRequest)

    // Assert
    prompt should include("4 traveler(s)")
    prompt should include("Suitable for 4 traveler(s)")
  }

  test("should handle long duration stay in accommodation search prompt") {
    // Arrange
    val longStayRequest = testSearchRequest.copy(
      checkIn = LocalDate.of(2024, 6, 1),
      checkOut = LocalDate.of(2024, 6, 15)
    )

    // Act
    val prompt = AccommodationSearchPrompt.buildAccommodationSearchPrompt(longStayRequest)

    // Assert
    prompt should include("14 nights")
    prompt should include("2024-06-01")
    prompt should include("2024-06-15")
  }

  test("should include JSON output format in accommodation search prompt") {
    // Act
    val prompt = AccommodationSearchPrompt.buildAccommodationSearchPrompt(testSearchRequest)

    // Assert
    prompt should include("JSON array")
    prompt should include("accommodationType")
    prompt should include("name")
    prompt should include("bookingLink")
    prompt should include("priceRange")
  }

  test("should include all accommodation types in prompt guidance") {
    // Act
    val prompt = AccommodationSearchPrompt.buildAccommodationSearchPrompt(testSearchRequest)

    // Assert
    prompt should include("Hotel")
    prompt should include("Airbnb")
    prompt should include("Apartment")
    prompt should include("Hostel")
    prompt should include("Guesthouse")
    prompt should include("Other")
  }

  test("should handle mock accommodation provider fallback") {
    // Act
    val mockStays = MockAccommodationProvider.generateMockStays(
      testSearchRequest.location,
      testSearchRequest.checkIn,
      testSearchRequest.checkOut,
      testSearchRequest.travelers
    )

    // Assert
    mockStays should not be empty
    mockStays.length should be >= 3
    mockStays.length should be <= 6
    
    // Check first stay is always a hotel
    val firstStay = mockStays.head
    firstStay.accommodationType shouldBe AccommodationType.Hotel
    firstStay.location shouldBe "Paris, France"
    firstStay.checkIn shouldBe LocalDate.of(2024, 6, 15)
    firstStay.checkOut shouldBe LocalDate.of(2024, 6, 18)
    firstStay.name shouldBe defined
    firstStay.bookingLink shouldBe defined
    firstStay.priceRange shouldBe defined
  }

  test("should handle parallel mock accommodation search") {
    // Act & Assert
    val result = MockAccommodationProvider.searchAccommodationsParallel(testSearchRequests)

    result.unsafeRunSync() should not be empty
    val allStays = result.unsafeRunSync()
    
    // Should have stays for both locations
    allStays.exists(_.location == "Paris, France") shouldBe true
    allStays.exists(_.location == "London, UK") shouldBe true
    
    // Should have reasonable number of total stays
    allStays.length should be >= 6 // At least 3 per location
    allStays.length should be <= 12 // At most 6 per location
  }

  test("should validate accommodation search request structure") {
    // Assert
    testSearchRequest.location shouldBe "Paris, France"
    testSearchRequest.checkIn shouldBe LocalDate.of(2024, 6, 15)
    testSearchRequest.checkOut shouldBe LocalDate.of(2024, 6, 18)
    testSearchRequest.travelers shouldBe 2
    
    // Check date logic
    testSearchRequest.checkOut.isAfter(testSearchRequest.checkIn) shouldBe true
    java.time.temporal.ChronoUnit.DAYS.between(testSearchRequest.checkIn, testSearchRequest.checkOut) shouldBe 3
  }

  test("should handle different accommodation types in mock provider") {
    // Act
    val mockStays = MockAccommodationProvider.generateMockStays(
      "Test City",
      LocalDate.of(2024, 7, 1),
      LocalDate.of(2024, 7, 3),
      2
    )

    // Assert
    val accommodationTypes = mockStays.map(_.accommodationType).distinct
    accommodationTypes should contain(AccommodationType.Hotel)
    
    // Should have variety of types
    accommodationTypes.length should be >= 2
    
    // All stays should have required fields
    mockStays.foreach { stay =>
      stay.location shouldBe "Test City"
      stay.name shouldBe defined
      stay.bookingLink shouldBe defined
      stay.priceRange shouldBe defined
    }
  }

  test("should handle edge case with zero travelers") {
    // Arrange
    val zeroTravelerRequest = testSearchRequest.copy(travelers = 0)

    // Act
    val prompt = AccommodationSearchPrompt.buildAccommodationSearchPrompt(zeroTravelerRequest)

    // Assert
    prompt should include("0 traveler(s)")
    prompt should include("Suitable for 0 traveler(s)")
  }

  test("should handle edge case with same day check-in and check-out") {
    // Arrange
    val sameDayRequest = testSearchRequest.copy(
      checkIn = LocalDate.of(2024, 6, 15),
      checkOut = LocalDate.of(2024, 6, 15)
    )

    // Act
    val prompt = AccommodationSearchPrompt.buildAccommodationSearchPrompt(sameDayRequest)

    // Assert
    prompt should include("0 nights")
    prompt should include("2024-06-15")
  }

  test("should validate JSON structure in prompt") {
    // Act
    val prompt = AccommodationSearchPrompt.buildAccommodationSearchPrompt(testSearchRequest)

    // Assert
    prompt should include("```json")
    prompt should include("```")
    prompt should include("\"accommodationType\":")
    prompt should include("\"name\":")
    prompt should include("\"bookingLink\":")
    prompt should include("\"priceRange\":")
  }

  test("should include tool usage instructions in MCP-enabled prompt") {
    // Act
    val prompt = AccommodationSearchPrompt.buildMCPEnabledAccommodationSearchPrompt(testSearchRequest)

    // Assert
    prompt should include("Please begin your MCP-enhanced search")
    prompt should include("using the appropriate tools")
    prompt should include("real-time availability")
    prompt should include("Current Pricing")
  }
}
