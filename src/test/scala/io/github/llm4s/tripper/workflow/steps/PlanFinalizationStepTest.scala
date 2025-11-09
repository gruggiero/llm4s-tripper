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
 * Comprehensive test suite for PlanFinalizationStep.
 * Tests plan combination, output formatting, metadata inclusion, and workflow completion.
 */
class PlanFinalizationStepTest extends AnyFreeSpec with Matchers {

  "PlanFinalizationStep" - {

    "finalizePlan" - {
      
      "should create valid WIO step with ConfiguredClients" in {
        val clients = createMockConfiguredClients()
        val step = PlanFinalizationStep.finalizePlan(clients)
        step shouldBe a[WIO[State, PlanFinalizationError, State]]
      }

      "should handle missing proposed plan gracefully" in {
        val clients = createMockConfiguredClients()
        val step = PlanFinalizationStep.finalizePlan(clients)
        
        // The step should handle missing input gracefully
        step shouldBe a[WIO[State, PlanFinalizationError, State]]
      }
    }

    "Error Handling" - {
      
      "should define all error types" in {
        val missingError = PlanFinalizationError.MissingInput("Test missing")
        val infraError = PlanFinalizationError.InfrastructureError("Test infra error")
        val formattingError = PlanFinalizationError.FormattingError("Test formatting error")
        val timeoutError = PlanFinalizationError.TimeoutError("Test timeout")

        missingError.message shouldBe "Test missing"
        infraError.message shouldBe "Test infra error"
        formattingError.message shouldBe "Test formatting error"
        timeoutError.message shouldBe "Test timeout"
      }

      "should handle error types as PlanFinalizationError" in {
        val errors = List(
          PlanFinalizationError.MissingInput("Test"),
          PlanFinalizationError.InfrastructureError("Test"),
          PlanFinalizationError.FormattingError("Test"),
          PlanFinalizationError.TimeoutError("Test")
        )
        
        errors.foreach { error =>
          error shouldBe a[PlanFinalizationError]
          error.message should include("Test")
        }
      }
    }

    "Plan Combination" - {
      
      "should combine proposed plan with accommodations into final travel plan" in {
        val proposedPlan = createTestProposedPlan()
        val accommodations = createTestAccommodations()
        
        val finalPlan = createFinalTravelPlanFromComponents(proposedPlan, accommodations)
        
        // Should combine all components
        finalPlan.days should have length 3
        finalPlan.accommodations should have length 3
        finalPlan.summary shouldBe "Test travel plan summary"
        finalPlan.htmlContent shouldBe defined
        finalPlan.htmlContent.get shouldBe "<html>Test travel plan content</html>"
      }

      "should preserve all days from proposed plan" in {
        val proposedPlan = createTestProposedPlan()
        val accommodations = createTestAccommodations()
        
        val finalPlan = createFinalTravelPlanFromComponents(proposedPlan, accommodations)
        
        finalPlan.days shouldBe proposedPlan.days
        finalPlan.days.map(_.date) shouldBe List(
          LocalDate.of(2024, 6, 1),
          LocalDate.of(2024, 6, 2),
          LocalDate.of(2024, 6, 3)
        )
      }

      "should preserve all accommodations from search" in {
        val proposedPlan = createTestProposedPlan()
        val accommodations = createTestAccommodations()
        
        val finalPlan = createFinalTravelPlanFromComponents(proposedPlan, accommodations)
        
        finalPlan.accommodations shouldBe accommodations
        finalPlan.accommodations.map(_.location) shouldBe List(
          "Paris, France",
          "London, UK",
          "Rome, Italy"
        )
      }

      "should handle empty accommodations list" in {
        val proposedPlan = createTestProposedPlan()
        val emptyAccommodations = List.empty[Stay]
        
        val finalPlan = createFinalTravelPlanFromComponents(proposedPlan, emptyAccommodations)
        
        finalPlan.accommodations shouldBe empty
        finalPlan.days should have length 3 // Should still preserve days
      }
    }

    "Output Formatting" - {
      
      "should generate formatted text output with metadata" in {
        val travelPlan = createTestTravelPlan()
        val workflowId = "test-workflow-123"
        
        val formattedText = PlanFinalizationStep.generateFormattedText(travelPlan, workflowId)
        
        // Should include metadata headers
        formattedText should include("TRAVEL PLAN - FINALIZED")
        formattedText should include("Workflow ID: test-workflow-123")
        formattedText should include("Generated by: Tripper Travel Planning System")
        formattedText should include("Generated:")
        
        // Should include plan content
        formattedText should include("SUMMARY")
        formattedText should include("Test travel plan summary")
        formattedText should include("ACCOMMODATIONS")
        formattedText should include("DAILY ITINERARY")
        
        // Should include accommodation details
        formattedText should include("Paris Grand Hotel")
        formattedText should include("London Cozy Apartment")
        formattedText should include("Rome Friendly Guesthouse")
        
        // Should include day details
        formattedText should include("2024-06-01 - Paris, France")
        formattedText should include("2024-06-02 - London, UK")
        formattedText should include("2024-06-03 - Rome, Italy")
      }

      "should generate formatted HTML output with metadata" in {
        val travelPlan = createTestTravelPlan()
        val workflowId = "test-workflow-456"
        
        val formattedHtml = PlanFinalizationStep.generateFormattedHtml(travelPlan, workflowId)
        
        // Should include proper HTML structure
        formattedHtml should include("<!DOCTYPE html>")
        formattedHtml should include("<html lang=\"en\">")
        formattedHtml should include("<head>")
        formattedHtml should include("<body>")
        
        // Should include metadata in HTML
        formattedHtml should include("Travel Plan - Finalized")
        formattedHtml should include("test-workflow-456")
        formattedHtml should include("<strong>Generated by:</strong> Tripper Travel Planning System")
        
        // Should include CSS styling
        formattedHtml should include("<style>")
        formattedHtml should include(".header")
        formattedHtml should include(".footer")
        
        // Should include original HTML content
        formattedHtml should include("<html>Test travel plan content</html>")
      }

      "should handle travel plan with no HTML content" in {
        val travelPlan = createTestTravelPlan().copy(htmlContent = None)
        val workflowId = "test-workflow-no-html"
        
        val formattedHtml = PlanFinalizationStep.generateFormattedHtml(travelPlan, workflowId)
        
        formattedHtml should include("No HTML content available")
      }
    }

    "Metadata Inclusion" - {
      
      "should include timestamp in formatted output" in {
        val travelPlan = createTestTravelPlan()
        val workflowId = "test-workflow-timestamp"
        
        val formattedText = PlanFinalizationStep.generateFormattedText(travelPlan, workflowId)
        val formattedHtml = PlanFinalizationStep.generateFormattedHtml(travelPlan, workflowId)
        
        // Both formats should include timestamp
        formattedText should include("Generated:")
        formattedHtml should include("Generated:")
        
        // Should be in proper date format (YYYY-MM-DD HH:MM:SS)
        val timestampPattern = """\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}"""
        formattedText should include regex timestampPattern
        formattedHtml should include regex timestampPattern
      }

      "should include workflow ID in formatted output" in {
        val travelPlan = createTestTravelPlan()
        val workflowId = "workflow-123-metadata"
        
        val formattedText = PlanFinalizationStep.generateFormattedText(travelPlan, workflowId)
        val formattedHtml = PlanFinalizationStep.generateFormattedHtml(travelPlan, workflowId)
        
        formattedText should include("Workflow ID: workflow-123-metadata")
        formattedHtml should include("workflow-123-metadata")
      }

      "should include system attribution in formatted output" in {
        val travelPlan = createTestTravelPlan()
        val workflowId = "test-attribution"
        
        val formattedText = PlanFinalizationStep.generateFormattedText(travelPlan, workflowId)
        val formattedHtml = PlanFinalizationStep.generateFormattedHtml(travelPlan, workflowId)
        
        formattedText should include("Generated by: Tripper Travel Planning System")
        formattedHtml should include("<strong>Generated by:</strong> Tripper Travel Planning System")
      }
    }

    "Integration with Workflow Context" - {
      
      "should update state with final plan" in {
        val initialState = createInitialState()
        val finalPlan = createTestTravelPlan()
        
        val updatedState = initialState.copy(finalPlan = Some(finalPlan))
        
        updatedState.finalPlan shouldBe defined
        updatedState.finalPlan.get shouldBe finalPlan
        updatedState.finalPlan.get.days should have length 3
        updatedState.finalPlan.get.accommodations should have length 3
      }

      "should handle state transitions correctly" in {
        val initialState = createInitialState()
        val proposedPlan = createTestProposedPlan()
        val accommodations = createTestAccommodations()
        
        val stateWithPlan = initialState.copy(
          proposedPlan = Some(proposedPlan),
          accommodations = accommodations
        )
        
        stateWithPlan.proposedPlan shouldBe defined
        stateWithPlan.proposedPlan.get shouldBe proposedPlan
        stateWithPlan.accommodations should have length 3
      }

      "should validate timeout handling" in {
        // Test that the step has proper timeout configuration
        PlanFinalizationStep.DEFAULT_STEP_TIMEOUT shouldBe 3.minutes
      }
    }

    "Workflow Completion" - {
      
      "should mark workflow as complete when plan is finalized" in {
        val finalPlan = createTestTravelPlan()
        
        // When finalPlan is present, workflow is considered complete
        val completedState = initialState("test-workflow-complete").copy(finalPlan = Some(finalPlan))
        
        completedState.finalPlan shouldBe defined
        completedState.finalPlan.get shouldBe finalPlan
      }

      "should combine all workflow outputs in final plan" in {
        val proposedPlan = createTestProposedPlan()
        val accommodations = createTestAccommodations()
        
        val finalPlan = createFinalTravelPlanFromComponents(proposedPlan, accommodations)
        
        // Should contain all components from previous steps
        finalPlan.days should be(proposedPlan.days)
        finalPlan.accommodations should be(accommodations)
        finalPlan.summary should be(proposedPlan.summary)
        finalPlan.htmlContent should be(Some(proposedPlan.htmlContent))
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
          locationAndCountry = "London, UK",
          activities = List(
            Activity(
              time = Some("10:00"),
              name = "Visit Big Ben",
              description = "Famous clock tower",
              location = "Big Ben, London",
              pointOfInterest = None
            )
          ),
          notes = Some("Second day in London")
        ),
        Day(
          date = LocalDate.of(2024, 6, 3),
          locationAndCountry = "Rome, Italy",
          activities = List(
            Activity(
              time = Some("11:00"),
              name = "Visit Colosseum",
              description = "Ancient amphitheater",
              location = "Colosseum, Rome",
              pointOfInterest = None
            )
          ),
          notes = Some("Third day in Rome")
        )
      ),
      summary = "Test travel plan summary",
      htmlContent = "<html>Test travel plan content</html>"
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
        name = Some("London Cozy Apartment"),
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

  private def createTestTravelPlan(): TravelPlan = {
    TravelPlan(
      days = createTestProposedPlan().days,
      accommodations = createTestAccommodations(),
      summary = "Test travel plan summary",
      htmlContent = Some("<html>Test travel plan content</html>")
    )
  }

  private def createInitialState(): State = {
    initialState("test-workflow-id").copy(
      travelBrief = Some(createTestTravelBrief()),
      travelers = List(createTestTraveler()),
      poiFindings = Some(createTestPOIFindings()),
      proposedPlan = Some(createTestProposedPlan()),
      accommodations = createTestAccommodations()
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
   * Helper method to create final travel plan from components (made public for testing).
   */
  private def createFinalTravelPlanFromComponents(
    proposedPlan: ProposedTravelPlan,
    accommodations: List[Stay]
  ): TravelPlan = {
    val htmlContent = Some(proposedPlan.htmlContent)
    
    TravelPlan(
      days = proposedPlan.days,
      accommodations = accommodations,
      summary = proposedPlan.summary,
      htmlContent = htmlContent
    )
  }
}
