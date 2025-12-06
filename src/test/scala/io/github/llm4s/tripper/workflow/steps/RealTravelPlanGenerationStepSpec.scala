package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import io.github.llm4s.tripper.domain.*
import org.llm4s.llmconnect.LLMClient
import org.llm4s.llmconnect.model.{CompletionOptions, Completion, AssistantMessage, Conversation, SystemMessage}
import org.llm4s.error.LLMError
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import io.github.llm4s.tripper.workflow.WorkflowError
import org.typelevel.log4cats.Logger
import org.typelevel.log4cats.slf4j.Slf4jLogger
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers
import org.scalatest.EitherValues.*

import java.time.LocalDate

class RealTravelPlanGenerationStepSpec extends AnyFunSuite with Matchers {

  implicit val logger: Logger[IO] = Slf4jLogger.getLogger[IO]

  test("should generate travel plan successfully with valid state") {
    // Setup test data
    val travelBrief = JourneyTravelBrief(
      from = "New York",
      to = "Paris",
      startDate = LocalDate.of(2024, 6, 1),
      endDate = LocalDate.of(2024, 6, 5),
      transportPreference = Some(TransportMode.Flight),
      additionalNotes = Some("Cultural trip with museums and food")
    )

    val travelers = List(
      Traveler(
        name = "John Doe",
        interests = List("museums", "history", "food"),
        dietaryRestrictions = List.empty,
        mobilityConsiderations = None
      )
    )

    val researchedPOIs = List(
      ResearchedPointOfInterest(
        pointOfInterest = PointOfInterest(
          name = "Louvre Museum",
          location = "Paris, France",
          description = "World's largest art museum",
          category = POICategory.Museum,
          estimatedDuration = Some("3 hours")
        ),
        research = "The Louvre is one of the world's most famous museums.",
        links = List(InternetResource("https://louvre.fr", Some("Official website"), Some("Louvre Museum official site"))),
        imageLinks = List.empty
      )
    )

    val poiFindings = PointOfInterestFindings(researchedPOIs)
    val testState = TravelPlanningState(
      workflowId = "test-workflow",
      startTime = java.time.LocalDateTime.now(),
      travelBrief = Some(travelBrief),
      travelers = travelers,
      itineraryIdeas = None,
      poiFindings = Some(poiFindings),
      proposedPlan = None,
      accommodations = List.empty,
      finalPlan = None,
      errors = List.empty,
      completed = false
    )

    // Create mock LLM client that returns a valid plan
    val mockLLMClient = new MockLLMClient(
      response = """{
        "summary": "A wonderful 5-day trip to Paris exploring museums and culture",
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
                  "estimatedDuration": "3 hours"
                }
              }
            ],
            "notes": "Remember to book museum tickets in advance"
          }
        ]
      }"""
    )

    val mockClients = ConfiguredClients(
      plannerClient = mockLLMClient,
      researcherClient = mockLLMClient,
      plannerOptions = CompletionOptions(temperature = 0.7, topP = 1.0, maxTokens = Some(4000)),
      researcherOptions = CompletionOptions(temperature = 0.7, topP = 1.0, maxTokens = Some(4000)),
      plannerSystemMessage = SystemMessage("You are a travel planner"),
      researcherSystemMessage = SystemMessage("You are a travel researcher")
    )

    // Execute the step
    val step = RealTravelPlanGenerationStep(mockClients, logger)
    val result = step(testState).unsafeRunSync()

    // Verify results
    result shouldBe a[Right[?, ?]]
    val updatedState = result.toOption.get
    updatedState.proposedPlan shouldBe defined
    updatedState.proposedPlan.get.days should have length 1
    updatedState.proposedPlan.get.summary should include("Paris")
    updatedState.proposedPlan.get.days.head.activities should have length 1
    updatedState.proposedPlan.get.days.head.activities.head.name should be("Visit Louvre Museum")
  }

  test("should return error when travel brief is missing") {
    val testState = TravelPlanningState(
      workflowId = "test-workflow",
      startTime = java.time.LocalDateTime.now(),
      travelBrief = None,
      travelers = List.empty,
      itineraryIdeas = None,
      poiFindings = Some(PointOfInterestFindings(List.empty)),
      proposedPlan = None,
      accommodations = List.empty,
      finalPlan = None,
      errors = List.empty,
      completed = false
    )

    val mockClients = createMockClients()
    val step = RealTravelPlanGenerationStep(mockClients, logger)
    val result = step(testState).unsafeRunSync()

    result shouldBe a[Left[WorkflowError, ?]]
    result.left.value shouldBe a[WorkflowError.TravelPlanGenerationWorkflowError]
    result.left.value.getMessage should include("Missing travel brief")
  }

  test("should return error when POI findings are missing") {
    val travelBrief = JourneyTravelBrief(
      from = "New York",
      to = "Paris",
      startDate = LocalDate.of(2024, 6, 1),
      endDate = LocalDate.of(2024, 6, 5),
      transportPreference = Some(TransportMode.Flight),
      additionalNotes = Some("Cultural trip")
    )

    val testState = TravelPlanningState(
      workflowId = "test-workflow",
      startTime = java.time.LocalDateTime.now(),
      travelBrief = Some(travelBrief),
      travelers = List.empty,
      itineraryIdeas = None,
      poiFindings = None,
      proposedPlan = None,
      accommodations = List.empty,
      finalPlan = None,
      errors = List.empty,
      completed = false
    )

    val mockClients = createMockClients()
    val step = RealTravelPlanGenerationStep(mockClients, logger)
    val result = step(testState).unsafeRunSync()

    result shouldBe a[Left[WorkflowError, ?]]
    result.left.value shouldBe a[WorkflowError.TravelPlanGenerationWorkflowError]
    result.left.value.getMessage should include("Missing POI findings")
  }

  test("should handle LLM service errors gracefully") {
    val travelBrief = JourneyTravelBrief(
      from = "New York",
      to = "Paris",
      startDate = LocalDate.of(2024, 6, 1),
      endDate = LocalDate.of(2024, 6, 5),
      transportPreference = Some(TransportMode.Flight),
      additionalNotes = Some("Cultural trip")
    )

    val testState = TravelPlanningState(
      workflowId = "test-workflow",
      startTime = java.time.LocalDateTime.now(),
      travelBrief = Some(travelBrief),
      travelers = List.empty,
      itineraryIdeas = None,
      poiFindings = Some(PointOfInterestFindings(List.empty)),
      proposedPlan = None,
      accommodations = List.empty,
      finalPlan = None,
      errors = List.empty,
      completed = false
    )

    // Create mock LLM client that returns an error
    val mockLLMClient = new MockLLMClient(
      response = "Error: Failed to generate plan",
      shouldFail = true
    )

    val mockClients = ConfiguredClients(
      plannerClient = mockLLMClient,
      researcherClient = mockLLMClient,
      plannerOptions = CompletionOptions(temperature = 0.7, topP = 1.0, maxTokens = Some(4000)),
      researcherOptions = CompletionOptions(temperature = 0.7, topP = 1.0, maxTokens = Some(4000)),
      plannerSystemMessage = SystemMessage("You are a travel planner"),
      researcherSystemMessage = SystemMessage("You are a travel researcher")
    )

    val step = RealTravelPlanGenerationStep(mockClients, logger)
    val result = step(testState).unsafeRunSync()

    result shouldBe a[Left[WorkflowError, ?]]
    result.left.value shouldBe a[WorkflowError.TravelPlanGenerationWorkflowError]
    result.left.value.getMessage should include("Plan generation failed")
  }

  private def createMockClients(): ConfiguredClients = {
    val mockLLMClient = new MockLLMClient("{\"error\": \"Failed to generate plan\"}")
    ConfiguredClients(
      plannerClient = mockLLMClient,
      researcherClient = mockLLMClient,
      plannerOptions = CompletionOptions(temperature = 0.7, topP = 1.0, maxTokens = Some(4000)),
      researcherOptions = CompletionOptions(temperature = 0.7, topP = 1.0, maxTokens = Some(4000)),
      plannerSystemMessage = SystemMessage("You are a travel planner"),
      researcherSystemMessage = SystemMessage("You are a travel researcher")
    )
  }

  /**
   * Mock LLM client for testing that can return custom responses.
   */
  class MockLLMClient(response: String, shouldFail: Boolean = false) extends LLMClient {
    override def getContextWindow(): Int = 128000
    
    override def getReserveCompletion(): Int = 4000
    
    override def complete(
      conversation: Conversation,
      options: CompletionOptions
    ): Either[LLMError, Completion] = {
      if (shouldFail) {
        throw new RuntimeException("Mock LLM client failure")
      } else {
        Right(Completion(
          id = "mock-completion-id",
          created = System.currentTimeMillis(),
          content = response,
          model = "gpt-4",
          message = AssistantMessage(response),
          usage = None
        ))
      }
    }
    
    override def streamComplete(
      conversation: Conversation,
      options: CompletionOptions,
      onChunk: org.llm4s.llmconnect.model.StreamedChunk => Unit
    ): Either[LLMError, Completion] = {
      complete(conversation, options)
    }
  }
}
