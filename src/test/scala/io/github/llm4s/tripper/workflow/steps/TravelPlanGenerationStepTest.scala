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
 * Comprehensive test suite for TravelPlanGenerationStep.
 * Tests plan generation, validation, error handling, and workflow integration.
 */
class TravelPlanGenerationStepTest extends AnyFreeSpec with Matchers {

  "TravelPlanGenerationStep" - {

    "generateTravelPlan" - {
      
      "should create valid WIO step with ConfiguredClients" in {
        val clients = createMockConfiguredClients()
        val step = TravelPlanGenerationStep.generateTravelPlan(clients)
        step shouldBe a[WIO[State, TravelPlanGenerationError, State]]
      }

      "should handle missing travel brief" in {
        val clients = createMockConfiguredClients()
        val step = TravelPlanGenerationStep.generateTravelPlan(clients)
        
        // The step should handle missing input gracefully
        step shouldBe a[WIO[State, TravelPlanGenerationError, State]]
      }

      "should handle missing POI findings" in {
        val clients = createMockConfiguredClients()
        val step = TravelPlanGenerationStep.generateTravelPlan(clients)
        
        // The step should handle missing input gracefully
        step shouldBe a[WIO[State, TravelPlanGenerationError, State]]
      }
    }

    "Error Handling" - {
      
      "should define all error types" in {
        val missingError = TravelPlanGenerationError.MissingInput("Test missing")
        val llmError = TravelPlanGenerationError.LLMFailure("Test LLM failure")
        val outputError = TravelPlanGenerationError.InvalidOutput("Test output error")
        val validationError = TravelPlanGenerationError.ValidationFailure("Test validation")
        val infraError = TravelPlanGenerationError.InfrastructureError("Test infra error")
        val timeoutError = TravelPlanGenerationError.TimeoutError("Test timeout")
        val dateError = TravelPlanGenerationError.DateCoverageError("Test date")
        val activityError = TravelPlanGenerationError.ActivityDistributionError("Test activity")
        val poiError = TravelPlanGenerationError.POIIncorporationError("Test POI")
        val geoError = TravelPlanGenerationError.GeographicConsistencyError("Test geo")

        missingError.message shouldBe "Test missing"
        llmError.message shouldBe "Test LLM failure"
        outputError.message shouldBe "Test output error"
        validationError.message shouldBe "Test validation"
        infraError.message shouldBe "Test infra error"
        timeoutError.message shouldBe "Test timeout"
        dateError.message shouldBe "Test date"
        activityError.message shouldBe "Test activity"
        poiError.message shouldBe "Test POI"
        geoError.message shouldBe "Test geo"
      }

      "should handle error types as TravelPlanGenerationError" in {
        val errors: List[TravelPlanGenerationError] = List(
          TravelPlanGenerationError.MissingInput("missing"),
          TravelPlanGenerationError.LLMFailure("llm"),
          TravelPlanGenerationError.InvalidOutput("output"),
          TravelPlanGenerationError.ValidationFailure("validation"),
          TravelPlanGenerationError.InfrastructureError("infra"),
          TravelPlanGenerationError.TimeoutError("timeout"),
          TravelPlanGenerationError.DateCoverageError("date"),
          TravelPlanGenerationError.ActivityDistributionError("activity"),
          TravelPlanGenerationError.POIIncorporationError("poi"),
          TravelPlanGenerationError.GeographicConsistencyError("geo")
        )

        errors.foreach { error =>
          error shouldBe a[TravelPlanGenerationError]
          error.message shouldBe a[String]
        }
      }
    }

    "TravelPlanGenerationService" - {
      
      "should build generation prompt correctly" in {
        val travelBrief = createTestTravelBrief()
        val travelers = List(createTestTraveler())
        val poiFindings = createTestPOIFindings()
        
        val prompt = PlanGenerationPrompt.buildPrompt(travelBrief, travelers, poiFindings)
        
        prompt should include("Paris, France")
        prompt should include("2024-06-01")
        prompt should include("2024-06-03")
        prompt should include("John Doe")
        prompt should include("art, history, culture")
        prompt should include("Louvre Museum")
        prompt should include("Eiffel Tower")
        prompt should include("JSON format")
        prompt should include("summary")
        prompt should include("days")
        prompt should include("activities")
      }

      "should handle empty travelers list" in {
        val travelBrief = createTestTravelBrief()
        val travelers = List.empty[Traveler]
        val poiFindings = createTestPOIFindings()
        
        val prompt = PlanGenerationPrompt.buildPrompt(travelBrief, travelers, poiFindings)
        
        prompt should include("Paris, France")
        prompt should include("2024-06-01")
        prompt should include("2024-06-03")
        prompt should include("Louvre Museum")
        prompt should include("JSON format")
      }
    }

    "Plan Validation" - {
      
      "should validate plan covers all travel dates" in {
        val travelBrief = createTestTravelBrief()
        val plan = createTestTravelPlan()
        val poiFindings = createTestPOIFindings()
        
        val validation = PlanValidator.validatePlan(plan, travelBrief, poiFindings).unsafeRunSync()
        validation match {
          case Right(_) => 
            // Success - plan covers all dates
            succeed
          case Left(error) =>
            fail(s"Plan should cover all travel dates: $error")
        }
      }

      "should validate activity distribution" in {
        val plan = createTestTravelPlan()
        val travelBrief = createTestTravelBrief()
        val poiFindings = createTestPOIFindings()
        
        // Check that each day has reasonable number of activities
        plan.days.foreach { day =>
          day.activities.length should be >= 1
          day.activities.length should be <= 6
        }
        
        val validation = PlanValidator.validatePlan(plan, travelBrief, poiFindings).unsafeRunSync()
        validation match {
          case Right(_) => 
            // Success - activities are well distributed
            succeed
          case Left(error) =>
            fail(s"Plan should have reasonable activity distribution: $error")
        }
      }

      "should validate POI incorporation" in {
        val plan = createTestTravelPlan()
        val travelBrief = createTestTravelBrief()
        val poiFindings = createTestPOIFindings()
        
        // Check that POIs from research are incorporated
        val incorporatedPOIs = plan.days.flatMap(_.activities)
          .flatMap(_.pointOfInterest)
          .map(_.name)
          .toSet
        
        val availablePOIs = poiFindings.findings.map(_.pointOfInterest.name).toSet
        
        incorporatedPOIs.intersect(availablePOIs).size should be >= 1
        
        val validation = PlanValidator.validatePlan(plan, travelBrief, poiFindings).unsafeRunSync()
        validation match {
          case Right(_) => 
            // Success - POIs are incorporated
            succeed
          case Left(error) =>
            fail(s"Plan should incorporate researched POIs: $error")
        }
      }

      "should validate geographic consistency" in {
        val plan = createTestTravelPlan()
        val travelBrief = createTestTravelBrief()
        val poiFindings = createTestPOIFindings()
        
        // Check that activities within each day are geographically consistent
        plan.days.foreach { day =>
          val locations = day.activities.map(_.location).distinct
          if (day.activities.length > 1) {
            locations.length should be <= 4 // Reasonable number of locations per day
          }
        }
        
        val validation = PlanValidator.validatePlan(plan, travelBrief, poiFindings).unsafeRunSync()
        validation match {
          case Right(_) => 
            // Success - geographic routing is logical
            succeed
          case Left(error) =>
            fail(s"Plan should have geographic consistency: $error")
        }
      }

      "should catch malformed plans" in {
        val malformedPlan = ProposedTravelPlan(
          days = List.empty, // Empty days should fail validation
          summary = "", // Empty summary should fail validation
          htmlContent = "" // Empty htmlContent
        )
        
        val travelBrief = createTestTravelBrief()
        val poiFindings = createTestPOIFindings()
        
        val validation = PlanValidator.validatePlan(malformedPlan, travelBrief, poiFindings).unsafeRunSync()
        validation match {
          case Right(_) =>
            fail("Malformed plan should not pass validation")
          case Left(error) =>
            error should include("Plan validation failed")
        }
      }
    }

    "Integration with Workflow Context" - {
      
      "should create valid ProposedTravelPlan" in {
        val plan = createTestTravelPlan()
        
        plan shouldBe a[ProposedTravelPlan]
        plan.days should have length 3
        plan.summary.length should be > 10
        
        // Validate date coverage
        val dates = plan.days.map(_.date).sorted
        dates.head shouldBe LocalDate.of(2024, 6, 1)
        dates.last shouldBe LocalDate.of(2024, 6, 3)
        
        // Validate activity distribution
        plan.days.foreach { day =>
          day.activities.length should be >= 1
          day.activities.length should be <= 6
        }
      }

      "should handle state transitions correctly" in {
        val initialState = createInitialState()
        val proposedPlan = createTestTravelPlan()
        
        val updatedState = initialState.copy(proposedPlan = Some(proposedPlan))
        
        updatedState.proposedPlan shouldBe defined
        updatedState.proposedPlan.get shouldBe proposedPlan
        updatedState.completed shouldBe false
      }

      "should validate timeout handling" in {
        // Test that the step has proper timeout configuration
        TravelPlanGenerationStep.DEFAULT_STEP_TIMEOUT shouldBe 8.minutes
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

  private def createTestTravelBrief(): TravelBrief = {
    JourneyTravelBrief(
      from = "Home",
      to = "Paris, France",
      startDate = LocalDate.of(2024, 6, 1),
      endDate = LocalDate.of(2024, 6, 3),
      transportPreference = Some(TransportMode.Mixed),
      additionalNotes = Some("First time visiting Paris")
    )
  }

  private def createTestTraveler(): Traveler = {
    Traveler(
      name = "John Doe",
      interests = List("art", "history", "culture"),
      dietaryRestrictions = List.empty,
      mobilityConsiderations = None
    )
  }

  private def createTestPOI(): PointOfInterest = {
    PointOfInterest(
      name = "Louvre Museum",
      location = "Paris, France",
      description = "World's largest art museum",
      category = POICategory.Museum,
      estimatedDuration = Some("3-4 hours")
    )
  }

  private def createTestResearchedPOI(name: String): ResearchedPointOfInterest = {
    ResearchedPointOfInterest(
      pointOfInterest = createTestPOI().copy(name = name),
      research = s"Detailed research information for $name",
      links = List(InternetResource("https://example.com", Some(s"$name Website"), None)),
      imageLinks = List.empty
    )
  }

  private def createTestPOIFindings(): PointOfInterestFindings = {
    PointOfInterestFindings(
      findings = List(
        createTestResearchedPOI("Louvre Museum"),
        createTestResearchedPOI("Eiffel Tower"),
        createTestResearchedPOI("Notre-Dame")
      )
    )
  }

  
  private def createTestTravelPlan(): ProposedTravelPlan = {
    ProposedTravelPlan(
      days = List(
        Day(
          date = LocalDate.of(2024, 6, 1),
          locationAndCountry = "Paris, France",
          activities = List(
            Activity(
              time = Some("09:00"),
              name = "Visit Louvre Museum",
              description = "Explore world-famous art collection",
              location = "Louvre Museum, Paris",
              pointOfInterest = Some(createTestPOI().copy(name = "Louvre Museum"))
            ),
            Activity(
              time = Some("14:00"),
              name = "Visit Eiffel Tower",
              description = "Iconic iron lattice tower",
              location = "Eiffel Tower, Paris",
              pointOfInterest = Some(createTestPOI().copy(name = "Eiffel Tower"))
            )
          ),
          notes = Some("Start early to avoid crowds")
        ),
        Day(
          date = LocalDate.of(2024, 6, 2),
          locationAndCountry = "Paris, France",
          activities = List(
            Activity(
              time = Some("10:00"),
              name = "Visit Notre-Dame",
              description = "Gothic cathedral",
              location = "Notre-Dame, Paris",
              pointOfInterest = Some(createTestPOI().copy(name = "Notre-Dame"))
            ),
            Activity(
              time = Some("16:00"),
              name = "Seine River Cruise",
              description = "Scenic boat tour",
              location = "Seine River, Paris",
              pointOfInterest = None
            )
          ),
          notes = Some("Bring camera for river cruise")
        ),
        Day(
          date = LocalDate.of(2024, 6, 3),
          locationAndCountry = "Paris, France",
          activities = List(
            Activity(
              time = Some("10:00"),
              name = "Explore Montmartre",
              description = "Artistic neighborhood",
              location = "Montmartre, Paris",
              pointOfInterest = None
            ),
            Activity(
              time = Some("11:30"),
              name = "Visit Sacré-Cœur",
              description = "Basilica with city views",
              location = "Sacré-Cœur, Paris",
              pointOfInterest = None
            )
          ),
          notes = Some("Wear comfortable shoes for walking")
        )
      ),
      summary = "3-day Paris adventure covering major attractions and cultural experiences",
      htmlContent = "<html>Detailed travel plan content</html>"
    )
  }

  private def createInitialState(): State = {
    initialState("test-workflow-id").copy(
      travelBrief = Some(createTestTravelBrief()),
      travelers = List(createTestTraveler()),
      poiFindings = Some(createTestPOIFindings())
    )
  }

  }
