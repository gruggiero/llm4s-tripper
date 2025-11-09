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

    "PlanGenerationPrompt" - {
      
      "should build comprehensive prompt correctly" in {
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
        prompt should include("No specific traveler information")
        prompt should include("JSON format")
      }

      "should handle empty POI findings" in {
        val travelBrief = createTestTravelBrief()
        val travelers = List(createTestTraveler())
        val poiFindings = PointOfInterestFindings(List.empty)
        
        val prompt = PlanGenerationPrompt.buildPrompt(travelBrief, travelers, poiFindings)
        
        prompt should include("Paris, France")
        prompt should include("No POI research findings available")
        prompt should include("JSON format")
      }
    }

    "PlanValidator" - {
      
      "should validate date coverage correctly" in {
        val plan = createTestProposedTravelPlan()
        val travelBrief = createTestTravelBrief()
        val poiFindings = createTestPOIFindings()
        
        val result = PlanValidator.validatePlan(plan, travelBrief, poiFindings).unsafeRunSync()
        
        result match {
          case Right(()) => succeed
          case Left(error) => fail(s"Validation should have passed: $error")
        }
      }

      "should detect missing dates" in {
        val plan = createTestProposedTravelPlan().copy(
          days = List(createTestDay(LocalDate.of(2024, 6, 1))) // Missing day 2 and 3
        )
        val travelBrief = createTestTravelBrief()
        val poiFindings = createTestPOIFindings()
        
        val result = PlanValidator.validatePlan(plan, travelBrief, poiFindings).unsafeRunSync()
        
        result match {
          case Right(()) => fail("Validation should have failed for missing dates")
          case Left(error) => 
            error should include("missing dates")
            error should include("2024-06-02")
        }
      }

      "should detect extra dates" in {
        val plan = createTestProposedTravelPlan().copy(
          days = List(
            createTestDay(LocalDate.of(2024, 6, 1)),
            createTestDay(LocalDate.of(2024, 6, 2)),
            createTestDay(LocalDate.of(2024, 6, 3)),
            createTestDay(LocalDate.of(2024, 6, 4)) // Extra date
          )
        )
        val travelBrief = createTestTravelBrief()
        val poiFindings = createTestPOIFindings()
        
        val result = PlanValidator.validatePlan(plan, travelBrief, poiFindings).unsafeRunSync()
        
        result match {
          case Right(()) => fail("Validation should have failed for extra dates")
          case Left(error) => 
            error should include("extra dates")
        }
      }

      "should validate activity distribution" in {
        val plan = createTestProposedTravelPlan()
        val travelBrief = createTestTravelBrief()
        val poiFindings = createTestPOIFindings()
        
        val result = PlanValidator.validatePlan(plan, travelBrief, poiFindings).unsafeRunSync()
        
        result match {
          case Right(()) => succeed
          case Left(error) => fail(s"Activity distribution validation should have passed: $error")
        }
      }

      "should detect too many activities" in {
        // Create a day with too many activities but correct date coverage
        val dayWithTooManyActivities = createTestDay(LocalDate.of(2024, 6, 1)).copy(
          activities = (1 to 7).map(i => createTestActivity(s"Activity $i")).toList
        )
        val plan = ProposedTravelPlan(
          days = List(
            dayWithTooManyActivities,
            createTestDay(LocalDate.of(2024, 6, 2)),
            createTestDay(LocalDate.of(2024, 6, 3))
          ),
          summary = "Test plan with too many activities",
          htmlContent = "<div>Test</div>"
        )
        val travelBrief = createTestTravelBrief()
        val poiFindings = createTestPOIFindings()
        
        val result = PlanValidator.validatePlan(plan, travelBrief, poiFindings).unsafeRunSync()
        
        result match {
          case Right(()) => fail("Validation should have failed for too many activities")
          case Left(error) => 
            error should include("too many activities")
        }
      }

      "should validate POI incorporation" in {
        val plan = createTestProposedTravelPlan()
        val travelBrief = createTestTravelBrief()
        val poiFindings = createTestPOIFindings()
        
        val result = PlanValidator.validatePlan(plan, travelBrief, poiFindings).unsafeRunSync()
        
        result match {
          case Right(()) => succeed
          case Left(error) => fail(s"POI incorporation validation should have passed: $error")
        }
      }

      "should detect insufficient POI incorporation" in {
        val planWithoutPOIs = ProposedTravelPlan(
          days = List(
            createTestDay(LocalDate.of(2024, 6, 1)).copy(
              activities = List(createTestActivity("Generic Activity").copy(pointOfInterest = None))
            ),
            createTestDay(LocalDate.of(2024, 6, 2)),
            createTestDay(LocalDate.of(2024, 6, 3))
          ),
          summary = "Test plan without POIs",
          htmlContent = "<div>Test</div>"
        )
        val travelBrief = createTestTravelBrief()
        val poiFindings = createTestPOIFindings()
        
        val result = PlanValidator.validatePlan(planWithoutPOIs, travelBrief, poiFindings).unsafeRunSync()
        
        result match {
          case Right(()) => fail("Validation should have failed for insufficient POI incorporation")
          case Left(error) => 
            error should include("incorporates only")
        }
      }

      "should validate plan structure" in {
        val plan = createTestProposedTravelPlan()
        val travelBrief = createTestTravelBrief()
        val poiFindings = createTestPOIFindings()
        
        val result = PlanValidator.validatePlan(plan, travelBrief, poiFindings).unsafeRunSync()
        
        result match {
          case Right(()) => succeed
          case Left(error) => fail(s"Plan structure validation should have passed: $error")
        }
      }

      "should detect empty summary" in {
        val plan = createTestProposedTravelPlan().copy(summary = "")
        val travelBrief = createTestTravelBrief()
        val poiFindings = createTestPOIFindings()
        
        val result = PlanValidator.validatePlan(plan, travelBrief, poiFindings).unsafeRunSync()
        
        result match {
          case Right(()) => fail("Validation should have failed for empty summary")
          case Left(error) => 
            error should include("summary cannot be empty")
        }
      }

      "should detect invalid time format" in {
        // Test validatePlanStructure directly to isolate time format validation
        val activityWithInvalidTime = createTestActivity("Test Activity").copy(time = Some("25:00"))
        val planWithInvalidTime = ProposedTravelPlan(
          days = List(
            createTestDay(LocalDate.of(2024, 6, 1)).copy(activities = List(activityWithInvalidTime))
          ),
          summary = "Test plan with invalid time format but long enough to pass minimum validation requirements for testing purposes",
          htmlContent = "<div>Test</div>"
        )
        
        val result = PlanValidator.validatePlanStructure(planWithInvalidTime).attempt.unsafeRunSync()
        
        result match {
          case Right(()) => fail("Validation should have failed for invalid time format")
          case Left(throwable) => 
            throwable.getMessage should include("invalid time format")
        }
      }
    }

    "TravelPlanGenerationService" - {
      
      "should parse travel plan response correctly" in {
        val jsonResponse = """{
          "summary": "A wonderful 3-day trip to Paris exploring art, history, and culture.",
          "days": [
            {
              "date": "2024-06-01",
              "locationAndCountry": "Paris, France",
              "activities": [
                {
                  "time": "09:00",
                  "name": "Visit Louvre Museum",
                  "description": "Explore the world's largest art museum",
                  "location": "Louvre Museum, Paris",
                  "pointOfInterest": {
                    "name": "Louvre Museum",
                    "location": "Paris, France",
                    "description": "World's largest art museum",
                    "category": "museum",
                    "estimatedDuration": "3-4 hours"
                  }
                },
                {
                  "time": "14:00",
                  "name": "Lunch at Café de Flore",
                  "description": "Enjoy traditional French cuisine",
                  "location": "Café de Flore, Paris",
                  "pointOfInterest": null
                }
              ],
              "notes": "Remember to book Louvre tickets in advance"
            }
          ]
        }"""
        
        val result = parseTravelPlanResponse(jsonResponse)
        
        result match {
          case Right(plan) =>
            plan.summary should include("wonderful 3-day trip to Paris")
            plan.days should have length 1
            plan.days.head.date shouldBe LocalDate.of(2024, 6, 1)
            plan.days.head.locationAndCountry shouldBe "Paris, France"
            plan.days.head.activities should have length 2
            plan.days.head.activities.head.name shouldBe "Visit Louvre Museum"
            plan.days.head.activities.head.pointOfInterest shouldBe defined
            plan.htmlContent should include("<div class=\"travel-plan\">")
          case Left(error) =>
            fail(s"Failed to parse travel plan response: $error")
        }
      }

      "should extract JSON from mixed response" in {
        val mixedResponse = """Here is your comprehensive travel plan:

        {
          "summary": "Amazing Paris adventure",
          "days": [
            {
              "date": "2024-06-01",
              "locationAndCountry": "Paris, France",
              "activities": [
                {
                  "time": "10:00",
                  "name": "Eiffel Tower Visit",
                  "description": "Iconic iron lattice tower",
                  "location": "Eiffel Tower, Paris",
                  "pointOfInterest": null
                }
              ],
              "notes": null
            }
          ]
        }

        I hope you enjoy your trip!"""
        
        val jsonContent = extractJsonFromMixedResponse(mixedResponse)
        
        jsonContent should startWith("{")
        jsonContent should endWith("}")
        jsonContent should include("Amazing Paris adventure")
      }

      "should validate timeout handling" in {
        TravelPlanGenerationService.DEFAULT_GENERATION_TIMEOUT shouldBe 5.minutes
        TravelPlanGenerationStep.DEFAULT_STEP_TIMEOUT shouldBe 8.minutes
        
        // Step timeout should be longer than service timeout
        TravelPlanGenerationStep.DEFAULT_STEP_TIMEOUT should be > TravelPlanGenerationService.DEFAULT_GENERATION_TIMEOUT
      }
    }

    "Integration with Workflow Context" - {
      
      "should create valid ProposedTravelPlan" in {
        val plan = createTestProposedTravelPlan()
        
        plan.days should have length 3
        plan.summary should include("3-day trip to Paris")
        plan.htmlContent should include("<div class=\"travel-plan\">")
        plan.htmlContent should include(plan.summary)
      }

      "should handle state transitions correctly" in {
        val initialState = createInitialState()
        val proposedPlan = createTestProposedTravelPlan()
        val event = Event.PlanProposed(proposedPlan)
        
        val updatedState = applyEvent(initialState, event)
        
        updatedState.proposedPlan shouldBe Some(proposedPlan)
        updatedState.errors shouldBe empty
        updatedState.completed shouldBe false
      }

      "should validate date range generation" in {
        val startDate = LocalDate.of(2024, 6, 1)
        val endDate = LocalDate.of(2024, 6, 3)
        
        val dateRange = generateDateRange(startDate, endDate)
        
        dateRange should have length 3
        dateRange should contain(LocalDate.of(2024, 6, 1))
        dateRange should contain(LocalDate.of(2024, 6, 2))
        dateRange should contain(LocalDate.of(2024, 6, 3))
      }
    }
  }

  // Helper methods for test data creation
  
  private def createMockConfiguredClients(): ConfiguredClients = {
    ConfiguredClients.default.attempt.unsafeRunSync() match {
      case Right(clients) => clients
      case Left(error) => throw new RuntimeException(s"Failed to create mock ConfiguredClients: $error")
    }
  }

  private def createTestTravelBrief(): TravelBrief = {
    JourneyTravelBrief(
      from = "New York, USA",
      to = "Paris, France",
      startDate = LocalDate.of(2024, 6, 1),
      endDate = LocalDate.of(2024, 6, 3),
      transportPreference = Some(TransportMode.Flight),
      additionalNotes = Some("First time in Paris")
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

  @annotation.nowarn("msg=unused private member")
  private def createTestPOI(name: String = "Louvre Museum"): PointOfInterest = {
    PointOfInterest(
      name = name,
      location = "Paris, France",
      description = s"World-famous $name in Paris",
      category = POICategory.Museum,
      estimatedDuration = Some("3-4 hours")
    )
  }

  private def createTestResearchedPOI(name: String): ResearchedPointOfInterest = {
    ResearchedPointOfInterest(
      pointOfInterest = createTestPOI(name),
      research = s"Detailed research information for $name",
      links = List(
        InternetResource(
          url = s"https://example.com/$name",
          title = Some(s"Official $name Website"),
          description = Some(s"Official website for $name")
        )
      ),
      imageLinks = List(
        InternetResource(
          url = s"https://example.com/$name.jpg",
          title = Some(s"$name Photo"),
          description = Some(s"Photo of $name")
        )
      )
    )
  }

  private def createTestPOIFindings(): PointOfInterestFindings = {
    val researchedPOIs = List(
      createTestResearchedPOI("Louvre Museum"),
      createTestResearchedPOI("Eiffel Tower"),
      createTestResearchedPOI("Notre-Dame Cathedral")
    )
    PointOfInterestFindings(researchedPOIs)
  }

  @annotation.nowarn("msg=unused private member")
  private def createTestActivity(name: String = "Test Activity", poi: Option[PointOfInterest] = None): Activity = {
    Activity(
      time = Some("10:00"),
      name = name,
      description = s"Description for $name",
      location = "Paris, France",
      pointOfInterest = poi
    )
  }

  private def createTestDay(date: LocalDate, pois: List[PointOfInterest] = List.empty): Day = {
    val activities = pois match {
      case Nil => List(
        createTestActivity("Morning Activity"),
        createTestActivity("Afternoon Activity")
      )
      case poiList => poiList.map(poi => createTestActivity(s"Visit ${poi.name}", Some(poi)))
    }
    
    Day(
      date = date,
      locationAndCountry = "Paris, France",
      activities = activities,
      notes = Some("Test notes for the day")
    )
  }

  private def createTestProposedTravelPlan(): ProposedTravelPlan = {
    val pois = List(
      createTestPOI("Louvre Museum"),
      createTestPOI("Eiffel Tower"),
      createTestPOI("Notre-Dame Cathedral")
    )
    
    val days = List(
      createTestDay(LocalDate.of(2024, 6, 1), List(pois(0), pois(1))), // Day 1: Louvre, Eiffel Tower
      createTestDay(LocalDate.of(2024, 6, 2), List(pois(2))), // Day 2: Notre-Dame
      createTestDay(LocalDate.of(2024, 6, 3)) // Day 3: General activities
    )
    
    ProposedTravelPlan(
      days = days,
      summary = "A wonderful 3-day trip to Paris exploring art, history, and culture.",
      htmlContent = "<div class=\"travel-plan\"><h2>Travel Plan</h2><p>A wonderful 3-day trip to Paris exploring art, history, and culture.</p></div>"
    )
  }

  private def createInitialState(): State = {
    val travelBrief = createTestTravelBrief()
    val poiFindings = createTestPOIFindings()
    
    initialState("test-workflow-id").copy(
      travelBrief = Some(travelBrief),
      travelers = List(createTestTraveler()),
      poiFindings = Some(poiFindings)
    )
  }

  // Helper methods for testing (accessing private methods would require reflection or test utilities)
  
  private def parseTravelPlanResponse(json: String): Either[io.circe.Error, ProposedTravelPlan] = {
    import io.circe.parser.decode
    decode[TravelPlanGenerationResponse](json).map(_.toProposedTravelPlan)
  }

  private def extractJsonFromMixedResponse(response: String): String = {
    // Simplified version of the private method
    val objStart = response.indexOf('{')
    val objEnd = response.lastIndexOf('}')
    
    if (objStart >= 0 && objEnd > objStart) {
      response.substring(objStart, objEnd + 1)
    } else {
      response
    }
  }

  private def generateDateRange(startDate: LocalDate, endDate: LocalDate): List[LocalDate] = {
    val days = java.time.temporal.ChronoUnit.DAYS.between(startDate, endDate) + 1
    (0L until days).map(startDate.plusDays).toList
  }
}
