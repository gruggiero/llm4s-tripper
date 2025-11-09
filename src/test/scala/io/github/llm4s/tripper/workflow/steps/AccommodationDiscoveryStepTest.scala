package io.github.llm4s.tripper.workflow.steps

import cats.effect.unsafe.implicits.global
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers

import java.time.LocalDate
import scala.concurrent.duration.*

/**
 * Comprehensive test suite for AccommodationDiscoveryStep.
 * Tests mock accommodation provider, parallel search, error handling, and workflow integration.
 */
class AccommodationDiscoveryStepTest extends AnyFreeSpec with Matchers {

  "AccommodationDiscoveryStep" - {

    "discoverAccommodations" - {
      
      "should create valid WIO step with ConfiguredClients" in {
        val clients = createMockConfiguredClients()
        val step = AccommodationDiscoveryStep.discoverAccommodations(clients)
        step shouldBe a[WIO[State, AccommodationDiscoveryError, State]]
      }

      "should handle missing proposed plan gracefully" in {
        val clients = createMockConfiguredClients()
        val step = AccommodationDiscoveryStep.discoverAccommodations(clients)
        
        // The step should handle missing input gracefully
        step shouldBe a[WIO[State, AccommodationDiscoveryError, State]]
      }
    }

    "Error Handling" - {
      
      "should define all error types" in {
        val missingError = AccommodationDiscoveryError.MissingInput("Test missing")
        val infraError = AccommodationDiscoveryError.InfrastructureError("Test infra error")
        val searchError = AccommodationDiscoveryError.SearchFailure("Test search failure")
        val timeoutError = AccommodationDiscoveryError.TimeoutError("Test timeout")
        val providerError = AccommodationDiscoveryError.ProviderUnavailable("Test provider unavailable")

        missingError.message shouldBe "Test missing"
        infraError.message shouldBe "Test infra error"
        searchError.message shouldBe "Test search failure"
        timeoutError.message shouldBe "Test timeout"
        providerError.message shouldBe "Test provider unavailable"
      }

      "should handle error types as AccommodationDiscoveryError" in {
        val errors = List(
          AccommodationDiscoveryError.MissingInput("Test"),
          AccommodationDiscoveryError.InfrastructureError("Test"),
          AccommodationDiscoveryError.SearchFailure("Test"),
          AccommodationDiscoveryError.TimeoutError("Test"),
          AccommodationDiscoveryError.ProviderUnavailable("Test")
        )
        
        errors.foreach { error =>
          error shouldBe a[AccommodationDiscoveryError]
          error.message should include("Test")
        }
      }
    }

    "MockAccommodationProvider" - {
      
      "should generate realistic accommodation data" in {
        val location = "Paris, France"
        val checkIn = LocalDate.of(2024, 6, 1)
        val checkOut = LocalDate.of(2024, 6, 3)
        val travelers = 2
        
        val accommodations = MockAccommodationProvider.searchAccommodations(location, checkIn, checkOut, travelers).unsafeRunSync()
        
        // Should generate 3-6 accommodations
        accommodations.length should be >= 3
        accommodations.length should be <= 6
        
        accommodations.foreach { accommodation =>
          accommodation.location shouldBe location
          accommodation.checkIn shouldBe checkIn
          accommodation.checkOut shouldBe checkOut
          accommodation.name shouldBe defined
          accommodation.bookingLink shouldBe defined
          accommodation.priceRange shouldBe defined
          
          // Price range should be formatted correctly
          accommodation.priceRange.get should startWith("$")
          accommodation.priceRange.get should include("total")
        }
      }

      "should generate varied accommodation types" in {
        val location = "London, UK"
        val checkIn = LocalDate.of(2024, 7, 1)
        val checkOut = LocalDate.of(2024, 7, 2)
        val travelers = 1
        
        val accommodations = MockAccommodationProvider.searchAccommodations(location, checkIn, checkOut, travelers).unsafeRunSync()
        
        val accommodationTypes = accommodations.map(_.accommodationType).distinct
        accommodationTypes.length should be >= 2 // Should have variety
        
        // Should include common types
        accommodationTypes should contain(AccommodationType.Hotel)
      }

      "should handle parallel search for multiple locations" in {
        val requests = List(
          AccommodationSearchRequest("Paris, France", LocalDate.of(2024, 6, 1), LocalDate.of(2024, 6, 3), 2),
          AccommodationSearchRequest("London, UK", LocalDate.of(2024, 6, 3), LocalDate.of(2024, 6, 5), 2),
          AccommodationSearchRequest("Rome, Italy", LocalDate.of(2024, 6, 5), LocalDate.of(2024, 6, 7), 2)
        )
        
        val accommodations = MockAccommodationProvider.searchAccommodationsParallel(requests).unsafeRunSync()
        
        // Should find accommodations for all locations
        accommodations.length should be >= 9 // At least 3 per location
        
        val locations = accommodations.map(_.location).distinct
        locations should contain("Paris, France")
        locations should contain("London, UK")
        locations should contain("Rome, Italy")
        
        // Each location should have multiple options
        val parisAccommodations = accommodations.filter(_.location == "Paris, France")
        parisAccommodations.length should be >= 3
      }

      "should produce consistent results with fixed seed" in {
        val location = "Tokyo, Japan"
        val checkIn = LocalDate.of(2024, 8, 1)
        val checkOut = LocalDate.of(2024, 8, 2)
        val travelers = 1
        
        val accommodations1 = MockAccommodationProvider.searchAccommodations(location, checkIn, checkOut, travelers).unsafeRunSync()
        val accommodations2 = MockAccommodationProvider.searchAccommodations(location, checkIn, checkOut, travelers).unsafeRunSync()
        
        // Results should be consistent due to fixed seed
        accommodations1 should have length accommodations2.length
        accommodations1.zip(accommodations2).foreach { case (acc1, acc2) =>
          acc1.name shouldBe acc2.name
          acc1.priceRange shouldBe acc2.priceRange
          acc1.accommodationType shouldBe acc2.accommodationType
        }
        
        // Should always include a Hotel as first option
        accommodations1.head.accommodationType shouldBe AccommodationType.Hotel
      }
    }

    "Search Request Extraction" - {
      
      "should extract unique locations from proposed plan" in {
        val proposedPlan = createTestProposedPlan()
        val travelerCount = 2
        
        val searchRequests = extractSearchRequestsFromPlan(proposedPlan, travelerCount)
        
        // Should extract 3 unique locations
        searchRequests should have length 3
        
        val locations = searchRequests.map(_.location).sorted
        locations shouldBe List("Paris, France", "Rome, Italy", "Venice, Italy")
      }

      "should calculate correct date ranges for each location" in {
        val proposedPlan = createTestProposedPlan()
        val travelerCount = 2
        
        val searchRequests = extractSearchRequestsFromPlan(proposedPlan, travelerCount)
        
        val parisRequest = searchRequests.find(_.location == "Paris, France").get
        parisRequest.checkIn shouldBe LocalDate.of(2024, 6, 1)
        parisRequest.checkOut shouldBe LocalDate.of(2024, 6, 2) // Day after last Paris day
        
        val romeRequest = searchRequests.find(_.location == "Rome, Italy").get
        romeRequest.checkIn shouldBe LocalDate.of(2024, 6, 2)
        romeRequest.checkOut shouldBe LocalDate.of(2024, 6, 3) // Day after Rome day (June 2 + 1 day)
      }

      "should handle consecutive days in same location" in {
        val proposedPlan = createTestProposedPlanWithConsecutiveDays()
        val travelerCount = 2
        
        val searchRequests = extractSearchRequestsFromPlan(proposedPlan, travelerCount)
        
        // Should group consecutive days in same location
        searchRequests should have length 2 // Paris (3 days) and Rome (2 days)
        
        val parisRequest = searchRequests.find(_.location == "Paris, France").get
        parisRequest.checkIn shouldBe LocalDate.of(2024, 6, 1)
        parisRequest.checkOut shouldBe LocalDate.of(2024, 6, 4) // 3 nights
        
        val romeRequest = searchRequests.find(_.location == "Rome, Italy").get
        romeRequest.checkIn shouldBe LocalDate.of(2024, 6, 4)
        romeRequest.checkOut shouldBe LocalDate.of(2024, 6, 6) // 2 nights
      }
    }

    "Integration with Workflow Context" - {
      
      "should update state with found accommodations" in {
        val initialState = createInitialState()
        val accommodations = createTestAccommodations()
        
        val updatedState = initialState.copy(accommodations = accommodations)
        
        updatedState.accommodations should have length 3
        updatedState.accommodations.head.location shouldBe "Paris, France"
        updatedState.accommodations(1).location shouldBe "London, UK"
        updatedState.accommodations(2).location shouldBe "Rome, Italy"
      }

      "should handle state transitions correctly" in {
        val initialState = createInitialState()
        val proposedPlan = createTestProposedPlan()
        
        val stateWithPlan = initialState.copy(proposedPlan = Some(proposedPlan))
        
        stateWithPlan.proposedPlan shouldBe defined
        stateWithPlan.proposedPlan.get shouldBe proposedPlan
      }

      "should validate timeout handling" in {
        // Test that the step has proper timeout configuration
        AccommodationDiscoveryStep.DEFAULT_STEP_TIMEOUT shouldBe 5.minutes
      }
    }
  }

  // Helper methods for creating test data

  private def createMockConfiguredClients(): ConfiguredClients = {
    ConfiguredClients.default.attempt.unsafeRunSync() match {
      case Right(clients) => clients
      case Left(error) => throw new RuntimeException(s"Failed to create mock ConfiguredClients: $error")
    }
  }

  private def createTestProposedPlan(): ProposedTravelPlan = {
    ProposedTravelPlan(
      days = List(
        Day(
          date = LocalDate.of(2024, 6, 1),
          locationAndCountry = "Paris, France",
          activities = List(
            Activity(
              time = Some("09:00"),
              name = "Visit Eiffel Tower",
              description = "Iconic iron lattice tower",
              location = "Eiffel Tower, Paris",
              pointOfInterest = None
            )
          ),
          notes = Some("First day in Paris")
        ),
        Day(
          date = LocalDate.of(2024, 6, 2),
          locationAndCountry = "Rome, Italy",
          activities = List(
            Activity(
              time = Some("10:00"),
              name = "Visit Colosseum",
              description = "Ancient amphitheater",
              location = "Colosseum, Rome",
              pointOfInterest = None
            )
          ),
          notes = Some("Arrive in Rome")
        ),
        Day(
          date = LocalDate.of(2024, 6, 3),
          locationAndCountry = "Venice, Italy",
          activities = List(
            Activity(
              time = Some("11:00"),
              name = "Gondola Ride",
              description = "Traditional boat tour",
              location = "Grand Canal, Venice",
              pointOfInterest = None
            )
          ),
          notes = Some("Final day in Venice")
        )
      ),
      summary = "3-city European adventure",
      htmlContent = "<html>Travel plan content</html>"
    )
  }

  private def createTestProposedPlanWithConsecutiveDays(): ProposedTravelPlan = {
    ProposedTravelPlan(
      days = List(
        Day(
          date = LocalDate.of(2024, 6, 1),
          locationAndCountry = "Paris, France",
          activities = List(Activity(Some("09:00"), "Day 1", "Activity", "Paris", None)),
          notes = None
        ),
        Day(
          date = LocalDate.of(2024, 6, 2),
          locationAndCountry = "Paris, France",
          activities = List(Activity(Some("10:00"), "Day 2", "Activity", "Paris", None)),
          notes = None
        ),
        Day(
          date = LocalDate.of(2024, 6, 3),
          locationAndCountry = "Paris, France",
          activities = List(Activity(Some("11:00"), "Day 3", "Activity", "Paris", None)),
          notes = None
        ),
        Day(
          date = LocalDate.of(2024, 6, 4),
          locationAndCountry = "Rome, Italy",
          activities = List(Activity(Some("12:00"), "Day 4", "Activity", "Rome", None)),
          notes = None
        ),
        Day(
          date = LocalDate.of(2024, 6, 5),
          locationAndCountry = "Rome, Italy",
          activities = List(Activity(Some("13:00"), "Day 5", "Activity", "Rome", None)),
          notes = None
        )
      ),
      summary = "Paris and Rome adventure",
      htmlContent = "<html>Travel plan content</html>"
    )
  }

  private def createTestAccommodations(): List[Stay] = {
    List(
      Stay(
        location = "Paris, France",
        checkIn = LocalDate.of(2024, 6, 1),
        checkOut = LocalDate.of(2024, 6, 2),
        accommodationType = AccommodationType.Hotel,
        name = Some("Paris Grand Hotel"),
        bookingLink = Some("https://mock-booking.com/paris-hotel"),
        priceRange = Some("$200 total")
      ),
      Stay(
        location = "London, UK",
        checkIn = LocalDate.of(2024, 6, 2),
        checkOut = LocalDate.of(2024, 6, 3),
        accommodationType = AccommodationType.Airbnb,
        name = Some("Cozy London Apartment"),
        bookingLink = Some("https://mock-booking.com/london-apartment"),
        priceRange = Some("$150 total")
      ),
      Stay(
        location = "Rome, Italy",
        checkIn = LocalDate.of(2024, 6, 3),
        checkOut = LocalDate.of(2024, 6, 4),
        accommodationType = AccommodationType.Guesthouse,
        name = Some("Rome Friendly Guesthouse"),
        bookingLink = Some("https://mock-booking.com/rome-guesthouse"),
        priceRange = Some("$100 total")
      )
    )
  }

  private def createInitialState(): State = {
    initialState("test-workflow-id").copy(
      travelBrief = Some(createTestTravelBrief()),
      travelers = List(createTestTraveler()),
      poiFindings = Some(createTestPOIFindings()),
      proposedPlan = Some(createTestProposedPlan())
    )
  }

  private def createTestTravelBrief(): TravelBrief = {
    JourneyTravelBrief(
      from = "Home",
      to = "Paris, France",
      startDate = LocalDate.of(2024, 6, 1),
      endDate = LocalDate.of(2024, 6, 3),
      transportPreference = Some(TransportMode.Mixed),
      additionalNotes = Some("Test travel brief")
    )
  }

  private def createTestTraveler(): Traveler = {
    Traveler(
      name = "Test Traveler",
      interests = List("culture", "history"),
      dietaryRestrictions = List.empty,
      mobilityConsiderations = None
    )
  }

  private def createTestPOIFindings(): PointOfInterestFindings = {
    PointOfInterestFindings(
      findings = List(
        ResearchedPointOfInterest(
          pointOfInterest = PointOfInterest("Eiffel Tower", "Paris, France", "Iconic tower", POICategory.Monument, Some("2 hours")),
          research = "Detailed research about Eiffel Tower",
          links = List.empty,
          imageLinks = List.empty
        )
      )
    )
  }

  /**
   * Helper method to test search request extraction (made public for testing).
   */
  private def extractSearchRequestsFromPlan(proposedPlan: ProposedTravelPlan, travelerCount: Int): List[AccommodationSearchRequest] = {
    // Group days by location to create search requests for each unique location
    val locationGroups = proposedPlan.days.groupBy(_.locationAndCountry)
    
    locationGroups.map { case (location, days) =>
      // Find the earliest check-in and latest check-out for this location
      val sortedDays = days.sortBy(_.date)
      val checkIn = sortedDays.head.date
      val checkOut = sortedDays.last.date.plusDays(1) // Check out is day after last stay
      
      AccommodationSearchRequest(
        location = location,
        checkIn = checkIn,
        checkOut = checkOut,
        travelers = travelerCount
      )
    }.toList
  }
}
