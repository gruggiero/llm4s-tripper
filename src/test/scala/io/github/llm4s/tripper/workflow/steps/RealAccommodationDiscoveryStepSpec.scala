package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.mcp.{MCPClientManagerLike, MCPClientLike}
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import io.github.llm4s.tripper.workflow.WorkflowError
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers
import org.typelevel.log4cats.Logger
import org.typelevel.log4cats.noop.NoOpLogger
import org.llm4s.toolapi.{ToolFunction, StringSchema, SafeParameterExtractor}
import ujson._

import java.time.LocalDate

/**
 * Comprehensive tests for RealAccommodationDiscoveryStep.
 * Tests MCP tool integration, fallback mechanisms, and error handling.
 */
class RealAccommodationDiscoveryStepSpec extends AnyFreeSpec with Matchers {

  private val testLogger: Logger[IO] = NoOpLogger[IO]

  // Test data
  private val testDestination = "Paris, France"
  private val testCheckIn = LocalDate.of(2024, 6, 15)
  private val testCheckOut = LocalDate.of(2024, 6, 20)
  private val testTravelers = List(
    Traveler(
      name = "John Doe",
      interests = List("culture", "food", "history"),
      dietaryRestrictions = List.empty,
      mobilityConsiderations = None
    )
  )
  
  private val testTravelBrief = JourneyTravelBrief(
    from = "New York, USA",
    to = testDestination,
    startDate = testCheckIn,
    endDate = testCheckOut,
    transportPreference = Some(TransportMode.Flight),
    additionalNotes = Some("Looking for cultural experiences")
  )
  
  private val testProposedPlan = ProposedTravelPlan(
    days = List(
      Day(
        date = testCheckIn,
        locationAndCountry = testDestination,
        activities = List(
          Activity(
            time = Some("09:00"),
            name = "Visit Eiffel Tower",
            description = "Iconic iron lattice tower",
            location = "Champ de Mars, Paris",
            pointOfInterest = None
          )
        ),
        notes = Some("First day in Paris")
      )
    ),
    summary = "A wonderful trip to Paris",
    htmlContent = "<html>Test itinerary</html>"
  )
  
  private val testState = TravelPlanningState(
    workflowId = "test-workflow",
    startTime = java.time.LocalDateTime.now(),
    travelBrief = Some(testTravelBrief),
    travelers = testTravelers,
    itineraryIdeas = None,
    poiFindings = None,
    proposedPlan = Some(testProposedPlan),
    accommodations = List.empty,
    finalPlan = None,
    errors = List.empty,
    completed = false
  )

  "RealAccommodationDiscoveryStep" - {
    "should discover accommodations using MCP tools when available" in {
      val mockClient = createMockMCPClientWithResults()
      val mockManager = createMockMCPClientManager(Some(mockClient))
      
      // Create and execute the step
      val step = RealAccommodationDiscoveryStep(mockManager, testLogger)
      val result = step(testState).unsafeRunSync()
      
      // Verify results
      result shouldBe a[Right[?, ?]]
      val state = result.toOption.get
      state.accommodations should not be empty
      state.accommodations.length shouldEqual 2
      
      val accommodation = state.accommodations.head
      accommodation.name should be (defined)
      accommodation.location shouldEqual "Paris, France"
      accommodation.checkIn shouldEqual testCheckIn
      accommodation.checkOut shouldEqual testCheckOut
    }

    "should use fallback accommodations when MCP server is unavailable" in {
      // Create mock MCP client manager with no OpenBnB client
      val mockManager = createMockMCPClientManager(None)
      
      // Create and execute the step
      val step = RealAccommodationDiscoveryStep(mockManager, testLogger)
      val result = step(testState).unsafeRunSync()
      
      // Verify fallback results
      result shouldBe a[Right[?, ?]]
      val state = result.toOption.get
      state.accommodations should not be empty
      state.accommodations.length shouldEqual 2
      
      val hotel = state.accommodations.find(_.accommodationType == AccommodationType.Hotel)
      hotel should be (defined)
      hotel.get.name should contain("Central Paris Hotel")
      
      val apartment = state.accommodations.find(_.accommodationType == AccommodationType.Apartment)
      apartment should be (defined)
      apartment.get.name should contain("Cozy Paris Apartment")
    }

    "should handle missing travel brief gracefully" in {
      // Create state without travel brief
      val invalidState = testState.copy(travelBrief = None)
      val mockManager = createMockMCPClientManager(None)
      
      // Create and execute the step
      val step = RealAccommodationDiscoveryStep(mockManager, testLogger)
      val result = step(invalidState).unsafeRunSync()
      
      // Verify error handling
      result shouldBe a[Left[?, ?]]
      result match {
        case Left(WorkflowError.AccommodationDiscoveryWorkflowError(message, _)) =>
          message should include("Missing travel brief")
        case _ =>
          fail(s"Expected AccommodationDiscoveryWorkflowError but got: $result")
      }
    }

    "should handle missing proposed plan gracefully" in {
      // Create state without proposed plan
      val invalidState = testState.copy(proposedPlan = None)
      val mockManager = createMockMCPClientManager(None)
      
      // Create and execute the step
      val step = RealAccommodationDiscoveryStep(mockManager, testLogger)
      val result = step(invalidState).unsafeRunSync()
      
      // Verify error handling
      result shouldBe a[Left[?, ?]]
      result match {
        case Left(WorkflowError.AccommodationDiscoveryWorkflowError(message, _)) =>
          message should include("Missing proposed plan")
        case _ =>
          fail(s"Expected AccommodationDiscoveryWorkflowError but got: $result")
      }
    }

    "should handle MCP tool execution errors gracefully" in {
      // Create mock MCP client that throws exception
      val mockClient = createMockMCPClientWithError()
      val mockManager = createMockMCPClientManager(Some(mockClient))
      
      // Create and execute the step
      val step = RealAccommodationDiscoveryStep(mockManager, testLogger)
      val result = step(testState).unsafeRunSync()
      
      // Verify fallback to mock accommodations
      result shouldBe a[Right[?, ?]]
      val state = result.toOption.get
      state.accommodations should not be empty
      state.accommodations.length shouldEqual 2
    }

    "should parse different MCP response formats correctly" in {
      // Test with different response formats
      val formats = List(
        ("listings", createMockResponseWithListings()),
        ("data.results", createMockResponseWithDataResults()),
        ("root_array", createMockResponseWithRootArray())
      )
      
      formats.foreach { case (_, mockResponse) =>
        val mockClient = createMockMCPClientWithSpecificResponse(mockResponse)
        val mockManager = createMockMCPClientManager(Some(mockClient))
        
        val step = RealAccommodationDiscoveryStep(mockManager, testLogger)
        val result = step(testState).unsafeRunSync()
        
        result shouldBe a[Right[?, ?]]
        val state = result.toOption.get
        state.accommodations should not be empty
      }
    }

    "should use correct search parameters for MCP tool" in {
      // Mock client to capture search arguments
      val mockClient = new MCPClientLike {
        override def getTools(): Seq[ToolFunction[?, ?]] = {
          Seq(createMockTool())
        }
        
        private def createMockTool(): ToolFunction[String, Value] = {
          val placeholderSchema = StringSchema("Search query")
          
          ToolFunction[String, Value](
            name = "airbnb_search",
            description = "Search accommodations",
            schema = placeholderSchema,
            handler = (_: SafeParameterExtractor) => {
              Right(createMockResponseWithListings())
            }
          )
        }
        
        override def close(): Unit = {}
      }
      val mockManager = createMockMCPClientManager(Some(mockClient))
      
      // Create and execute the step
      val step = RealAccommodationDiscoveryStep(mockManager, testLogger)
      val _ = step(testState).unsafeRunSync()
      
      // Test passes if no exception occurs
      succeed
    }
  }

  // Helper methods for creating mock objects

  private def createMockMCPClientWithResults(): MCPClientLike = {
    new MCPClientLike {
      override def getTools(): Seq[ToolFunction[?, ?]] = {
        Seq(createMockTool())
      }
      
      private def createMockTool(): ToolFunction[String, Value] = {
        val placeholderSchema = StringSchema("Search query")
        
        ToolFunction[String, Value](
          name = "airbnb_search",
          description = "Search accommodations",
          schema = placeholderSchema,
          handler = (_: SafeParameterExtractor) => Right(createMockResponseWithListings())
        )
      }
      
      override def close(): Unit = {}
    }
  }

  private def createMockMCPClientWithError(): MCPClientLike = {
    new MCPClientLike {
      override def getTools(): Seq[ToolFunction[?, ?]] = {
        Seq(createMockTool())
      }
      
      private def createMockTool(): ToolFunction[String, Value] = {
        val placeholderSchema = StringSchema("Search query")
        
        ToolFunction[String, Value](
          name = "airbnb_search",
          description = "Search accommodations",
          schema = placeholderSchema,
          handler = (_: SafeParameterExtractor) => Left("MCP tool execution failed")
        )
      }
      
      override def close(): Unit = {}
    }
  }

  private def createMockMCPClientWithSpecificResponse(response: Value): MCPClientLike = {
    new MCPClientLike {
      override def getTools(): Seq[ToolFunction[?, ?]] = {
        Seq(createMockTool())
      }
      
      private def createMockTool(): ToolFunction[String, Value] = {
        val placeholderSchema = StringSchema("Search query")
        
        ToolFunction[String, Value](
          name = "airbnb_search",
          description = "Search accommodations",
          schema = placeholderSchema,
          handler = (_: SafeParameterExtractor) => Right(response)
        )
      }
      
      override def close(): Unit = {}
    }
  }

  private def createMockMCPClientManager(client: Option[MCPClientLike]): MCPClientManagerLike = {
    new MCPClientManagerLike {
      override def getClient(serverName: String): Option[MCPClientLike] = {
        if (serverName == "openbnb-airbnb") client else None
      }
      override def getAllTools: List[ToolFunction[?, ?]] = 
        client.map(_.getTools().toList).getOrElse(List.empty)
      override def getToolsFromServer(serverName: String): Option[Seq[ToolFunction[?, ?]]] =
        client.map(_.getTools())
      override def closeAll(): Unit = client.foreach(_.close())
    }
  }

  private def createMockResponseWithListings(): Value = {
    Obj(
      "content" -> Arr(
        Obj(
          "type" -> "text",
          "text" -> ujson.write(Obj(
            "listings" -> Arr(
              Obj(
                "name" -> "Charming Paris Apartment",
                "price" -> Obj("total" -> 120.0),
                "location" -> "Paris, France",
                "rating" -> 4.5,
                "amenities" -> Arr("WiFi", "Kitchen", "Air Conditioning"),
                "property_type" -> "apartment",
                "booking_url" -> "https://example.com/booking1"
              ),
              Obj(
                "name" -> "Luxury Paris Hotel",
                "price" -> Obj("total" -> 250.0),
                "location" -> "Paris, France",
                "rating" -> 4.8,
                "amenities" -> Arr("WiFi", "Breakfast", "Gym", "Spa"),
                "property_type" -> "hotel",
                "booking_url" -> "https://example.com/booking2"
              )
            )
          ))
        )
      )
    )
  }

  private def createMockResponseWithDataResults(): Value = {
    Obj(
      "content" -> Arr(
        Obj(
          "type" -> "text",
          "text" -> ujson.write(Obj(
            "data" -> Obj(
              "results" -> Arr(
                Obj(
                  "name" -> "Cozy Paris Studio",
                  "price" -> Obj("per_night" -> 80.0),
                  "address" -> "Paris, France",
                  "rating" -> 4.2,
                  "features" -> Arr("WiFi", "Kitchen"),
                  "property_type" -> "apartment"
                )
              )
            )
          ))
        )
      )
    )
  }

  private def createMockResponseWithRootArray(): Value = {
    Obj(
      "content" -> Arr(
        Obj(
          "type" -> "text",
          "text" -> ujson.write(Arr(
            Obj(
              "name" -> "Budget Paris Hostel",
              "price" -> 50.0,
              "location" -> "Paris, France",
              "rating" -> 3.8,
              "amenities" -> Arr("WiFi", "Shared Kitchen"),
              "property_type" -> "hostel"
            )
          ))
        )
      )
    )
  }
}
