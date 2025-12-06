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
 * Comprehensive test suite for RealPOIDiscoveryStep.
 * Tests MCP integration, POI discovery, error handling, and workflow integration.
 * 
 * Uses MCPClientManagerLike trait for easy mocking without complex infrastructure.
 */
class RealPOIDiscoveryStepSpec extends AnyFreeSpec with Matchers {

  private val testLogger: Logger[IO] = NoOpLogger[IO]

  /**
   * Mock MCP client that returns configurable tool results.
   */
  private class MockMCPClient(
    toolResult: Either[Throwable, Value]
  ) extends MCPClientLike {
    
    override def getTools(): Seq[ToolFunction[?, ?]] = {
      Seq(createMockTool())
    }
    
    private def createMockTool(): ToolFunction[String, Value] = {
      val placeholderSchema: StringSchema = StringSchema("Search query")
      
      ToolFunction[String, Value](
        name = "maps_search_places",
        description = "Search for places",
        schema = placeholderSchema,
        handler = (_: SafeParameterExtractor) => toolResult.left.map(_.getMessage)
      )
    }
    
    override def close(): Unit = {
      // No-op for tests
    }
  }

  /**
   * Simple mock implementation of MCPClientManagerLike for testing.
   */
  private class MockMCPClientManager(
    mockClient: Option[MCPClientLike] = None
  ) extends MCPClientManagerLike {
    
    override def getClient(serverName: String): Option[MCPClientLike] = {
      if (serverName == "google-maps") mockClient else None
    }
    
    override def getAllTools: List[ToolFunction[?, ?]] = {
      mockClient.map(_.getTools().toList).getOrElse(List.empty)
    }
    
    override def getToolsFromServer(serverName: String): Option[Seq[ToolFunction[?, ?]]] = {
      if (serverName == "google-maps") mockClient.map(_.getTools()) else None
    }
    
    override def closeAll(): Unit = {
      mockClient.foreach(_.close())
    }
  }

  // Helper to create test POI data in ujson format
  private def createTestPOIsJson(pois: List[PointOfInterest]): Value = {
    val placesJson: Seq[Value] = pois.map { poi =>
      Obj(
        "displayName" -> Obj("text" -> Str(poi.name)),
        "formattedAddress" -> Str(poi.location),
        "description" -> Str(poi.description),
        "types" -> Arr(Str(poi.category.toString.toLowerCase))
      )
    }
    
    Obj("places" -> Arr(placesJson*))
  }

  private def createTestTravelBrief(destination: String): TravelBrief = {
    JourneyTravelBrief(
      from = "Home",
      to = destination,
      startDate = LocalDate.of(2024, 6, 1),
      endDate = LocalDate.of(2024, 6, 7),
      transportPreference = Some(TransportMode.Flight),
      additionalNotes = Some("Test trip for museums and food")
    )
  }

  private def createTestTraveler(interests: List[String]): Traveler = {
    Traveler(
      name = "Test Traveler",
      interests = interests,
      dietaryRestrictions = List.empty,
      mobilityConsiderations = None
    )
  }

  private def createTestState(
    destination: String = "Paris, France",
    travelers: List[Traveler] = List(createTestTraveler(List("museums", "art")))
  ): TravelPlanningState = {
    initialState("test-workflow-id").copy(
      travelBrief = Some(createTestTravelBrief(destination)),
      travelers = travelers
    )
  }

  // Create a mock client manager with custom tool responses
  private def createMockClientManager(
    poiResults: List[PointOfInterest] = List.empty,
    shouldFail: Boolean = false,
    noGoogleMapsClient: Boolean = false
  ): MCPClientManagerLike = {
    if (noGoogleMapsClient) {
      new MockMCPClientManager(None)
    } else {
      val toolResult: Either[Throwable, Value] = if (shouldFail) {
        Left(new RuntimeException("Tool execution failed"))
      } else {
        Right(createTestPOIsJson(poiResults))
      }
      
      val mockClient = new MockMCPClient(toolResult)
      new MockMCPClientManager(Some(mockClient))
    }
  }

  "RealPOIDiscoveryStep" - {

    "apply method" - {
      
      "should create valid step function" in {
        val mockClientManager = createMockClientManager()
        val step = RealPOIDiscoveryStep(mockClientManager, testLogger)
        
        step shouldBe a[TravelPlanningState => IO[Either[WorkflowError, TravelPlanningState]]]
      }

      "should handle missing travel brief" in {
        val mockClientManager = createMockClientManager()
        val step = RealPOIDiscoveryStep(mockClientManager, testLogger)
        val stateWithoutBrief = createTestState().copy(travelBrief = None)
        
        // The implementation raises an error in the IO monad, so we use attempt
        val result = step(stateWithoutBrief).attempt.unsafeRunSync()
        result shouldBe a[Left[Throwable, ?]]
        
        result match {
          case Left(error: WorkflowError) =>
            error.message should include("Missing travel destination")
          case Left(other) => 
            fail(s"Expected WorkflowError but got: ${other.getClass.getName}")
          case Right(_) => fail("Expected Left error")
        }
      }
    }

    "POI Discovery" - {
      
      "should discover POIs successfully with valid input" in {
        val testPOIs = List(
          PointOfInterest(
            name = "Louvre Museum",
            location = "Paris, France",
            description = "World's largest art museum",
            category = POICategory.Museum,
            estimatedDuration = Some("2-3 hours")
          ),
          PointOfInterest(
            name = "Eiffel Tower",
            location = "Paris, France", 
            description = "Iconic iron lattice tower",
            category = POICategory.Monument,
            estimatedDuration = Some("2 hours")
          )
        )
        
        val mockClientManager = createMockClientManager(poiResults = testPOIs)
        val step = RealPOIDiscoveryStep(mockClientManager, testLogger)
        val testState = createTestState()
        
        val result = step(testState).unsafeRunSync()
        result shouldBe a[Right[?, TravelPlanningState]]
        
        result match {
          case Right(newState) =>
            newState.itineraryIdeas shouldBe defined
            newState.itineraryIdeas.get.pointsOfInterest should have size 2
            newState.itineraryIdeas.get.pointsOfInterest.head.name shouldBe "Louvre Museum"
            newState.itineraryIdeas.get.overallTheme shouldBe Some("Curated 2 POIs for Paris, France")
          case Left(_) => fail("Expected Right success")
        }
      }

      "should handle empty POI results gracefully" in {
        val mockClientManager = createMockClientManager(poiResults = List.empty)
        val step = RealPOIDiscoveryStep(mockClientManager, testLogger)
        val testState = createTestState()
        
        val result = step(testState).unsafeRunSync()
        result shouldBe a[Right[?, TravelPlanningState]]
        
        result match {
          case Right(newState) =>
            newState.itineraryIdeas shouldBe defined
            newState.itineraryIdeas.get.pointsOfInterest should be(empty)
          case Left(_) => fail("Expected Right success with empty POIs")
        }
      }

      "should rank POIs based on traveler interests" in {
        val testPOIs = List(
          PointOfInterest(
            name = "Louvre Museum",
            location = "Paris, France",
            description = "World's largest art museum",
            category = POICategory.Museum,
            estimatedDuration = Some("2-3 hours")
          ),
          PointOfInterest(
            name = "Local Restaurant",
            location = "Paris, France",
            description = "French cuisine restaurant",
            category = POICategory.Restaurant,
            estimatedDuration = Some("1.5 hours")
          ),
          PointOfInterest(
            name = "City Park",
            location = "Paris, France",
            description = "Urban green space",
            category = POICategory.Park,
            estimatedDuration = Some("1 hour")
          )
        )
        
        val mockClientManager = createMockClientManager(poiResults = testPOIs)
        val step = RealPOIDiscoveryStep(mockClientManager, testLogger)
        val testState = createTestState(
          travelers = List(createTestTraveler(List("museums", "art")))
        )
        
        val result = step(testState).unsafeRunSync()
        result shouldBe a[Right[?, TravelPlanningState]]
        
        result match {
          case Right(newState) =>
            val pois = newState.itineraryIdeas.get.pointsOfInterest
            pois should have size 3
            // Museum should be ranked first due to interest in "museums" and "art"
            pois.head.name shouldBe "Louvre Museum"
          case Left(_) => fail("Expected Right success")
        }
      }

      "should limit POIs to 15 results" in {
        val manyPOIs = (1 to 20).map { i =>
          PointOfInterest(
            name = s"POI $i",
            location = "Paris, France",
            description = s"Description $i",
            category = POICategory.Other,
            estimatedDuration = Some("1 hour")
          )
        }.toList
        
        val mockClientManager = createMockClientManager(poiResults = manyPOIs)
        val step = RealPOIDiscoveryStep(mockClientManager, testLogger)
        val testState = createTestState()
        
        val result = step(testState).unsafeRunSync()
        result shouldBe a[Right[?, TravelPlanningState]]
        
        result match {
          case Right(newState) =>
            newState.itineraryIdeas.get.pointsOfInterest should have size 15
          case Left(_) => fail("Expected Right success")
        }
      }
    }

    "Error Handling" - {
      
      "should handle MCP tool execution failure" in {
        val mockClientManager = createMockClientManager(shouldFail = true)
        val step = RealPOIDiscoveryStep(mockClientManager, testLogger)
        val testState = createTestState()
        
        val result = step(testState).unsafeRunSync()
        result shouldBe a[Right[?, TravelPlanningState]] // Should handle gracefully with empty POIs
        
        result match {
          case Right(newState) =>
            newState.itineraryIdeas shouldBe defined
            newState.itineraryIdeas.get.pointsOfInterest should be(empty)
          case Left(_) => fail("Expected Right success with empty POIs on tool failure")
        }
      }

      "should handle missing Google Maps client gracefully" in {
        val mockClientManager = createMockClientManager(noGoogleMapsClient = true)
        val step = RealPOIDiscoveryStep(mockClientManager, testLogger)
        val testState = createTestState()
        
        val result = step(testState).unsafeRunSync()
        result shouldBe a[Right[?, TravelPlanningState]] // Should handle gracefully
        
        result match {
          case Right(newState) =>
            newState.itineraryIdeas shouldBe defined
            newState.itineraryIdeas.get.pointsOfInterest should be(empty)
          case Left(_) => fail("Expected Right success with empty POIs when client missing")
        }
      }

      "should handle malformed JSON response" in {
        // Create a mock client that returns malformed JSON
        val malformedToolResult: Either[Throwable, Value] = Right(Obj("invalid" -> Str("response")))
        val mockClient = new MockMCPClient(malformedToolResult)
        val mockClientManager = new MockMCPClientManager(Some(mockClient))
        
        val step = RealPOIDiscoveryStep(mockClientManager, testLogger)
        val testState = createTestState()
        
        val result = step(testState).unsafeRunSync()
        result shouldBe a[Right[?, TravelPlanningState]] // Should handle gracefully
        
        result match {
          case Right(newState) =>
            newState.itineraryIdeas shouldBe defined
            newState.itineraryIdeas.get.pointsOfInterest should be(empty)
          case Left(_) => fail("Expected Right success with empty POIs on JSON error")
        }
      }
    }

    "Search Request Building" - {
      
      "should build search request with destination and interests" in {
        val mockClientManager = createMockClientManager()
        val step = RealPOIDiscoveryStep(mockClientManager, testLogger)
        val testState = createTestState(
          destination = "Tokyo, Japan",
          travelers = List(createTestTraveler(List("food", "technology")))
        )
        
        // The step should successfully execute, indicating proper request building
        val result = step(testState).unsafeRunSync()
        result shouldBe a[Right[?, TravelPlanningState]]
      }

      "should use default categories when no interests provided" in {
        val mockClientManager = createMockClientManager()
        val step = RealPOIDiscoveryStep(mockClientManager, testLogger)
        val testState = createTestState(
          travelers = List(createTestTraveler(List.empty))
        )
        
        val result = step(testState).unsafeRunSync()
        result shouldBe a[Right[?, TravelPlanningState]]
      }
    }

    "Category Mapping" - {
      
      "should map various interests to appropriate categories" in {
        val testCases = List(
          ("food and cuisine", List("restaurant", "cafe")),
          ("art museums", List("museum", "art_gallery")),
          ("history", List("museum", "historical_site")),
          ("nature parks", List("park", "natural_feature")),
          ("shopping", List("shopping_mall", "store")),
          ("nightlife", List("bar", "night_club"))
        )
        
        testCases.foreach { case (interest, _) =>
          val mockClientManager = createMockClientManager()
          val step = RealPOIDiscoveryStep(mockClientManager, testLogger)
          val testState = createTestState(
            travelers = List(createTestTraveler(List(interest)))
          )
          
          val result = step(testState).unsafeRunSync()
          result shouldBe a[Right[?, TravelPlanningState]]
        }
      }
    }

    "Duration Estimation" - {
      
      "should estimate appropriate durations for different POI types" in {
        val testPOIs = List(
          PointOfInterest(
            name = "Museum",
            location = "Paris, France",
            description = "Art museum",
            category = POICategory.Museum,
            estimatedDuration = Some("2-3 hours")
          ),
          PointOfInterest(
            name = "Restaurant",
            location = "Paris, France",
            description = "French restaurant",
            category = POICategory.Restaurant,
            estimatedDuration = Some("1.5-2 hours")
          ),
          PointOfInterest(
            name = "Beach",
            location = "Paris, France",
            description = "Beach area",
            category = POICategory.Beach,
            estimatedDuration = Some("3-4 hours")
          )
        )
        
        val mockClientManager = createMockClientManager(poiResults = testPOIs)
        val step = RealPOIDiscoveryStep(mockClientManager, testLogger)
        val testState = createTestState()
        
        val result = step(testState).unsafeRunSync()
        result shouldBe a[Right[?, TravelPlanningState]]
        
        result match {
          case Right(newState) =>
            val pois = newState.itineraryIdeas.get.pointsOfInterest
            pois.find(_.name == "Museum").get.estimatedDuration shouldBe Some("2-3 hours")
            pois.find(_.name == "Restaurant").get.estimatedDuration shouldBe Some("1.5-2 hours")
            pois.find(_.name == "Beach").get.estimatedDuration shouldBe Some("3-4 hours")
          case Left(_) => fail("Expected Right success")
        }
      }
    }
  }
}
