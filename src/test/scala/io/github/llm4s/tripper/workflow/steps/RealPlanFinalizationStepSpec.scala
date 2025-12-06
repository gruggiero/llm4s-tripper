package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import io.github.llm4s.tripper.workflow.WorkflowError
import org.llm4s.llmconnect.LLMClient
import org.llm4s.llmconnect.model.{Completion, CompletionOptions, AssistantMessage, SystemMessage, Conversation}
import org.llm4s.error.LLMError
import org.typelevel.log4cats.Logger
import org.typelevel.log4cats.noop.NoOpLogger
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import java.time.{LocalDate, LocalDateTime}
import java.util.UUID

class RealPlanFinalizationStepSpec extends AnyFunSuite with Matchers {

  implicit val logger: Logger[IO] = NoOpLogger[IO]

  test("RealPlanFinalizationStep should finalize plan with LLM enhancements") {
    // Given
    val mockLLMClient = new MockLLMClient(
      """
        |## Practical Tips
        |- Book restaurants in advance
        |- Bring a power adapter
        |
        |## Budget Information
        |- Accommodations: 2 stays for 2 days
        |- Activities: 2 activities planned
        |- Estimated meals: 2 days × 1 travelers
        |
        |## Packing List
        |- Passport
        |- Comfortable shoes
        |""".stripMargin
    )
    
    val mockClients = ConfiguredClients(
      researcherClient = mockLLMClient,
      plannerClient = mockLLMClient,
      researcherOptions = CompletionOptions(),
      plannerOptions = CompletionOptions(),
      plannerSystemMessage = SystemMessage("You are a travel planner"),
      researcherSystemMessage = SystemMessage("You are a travel researcher")
    )
    
    val step = RealPlanFinalizationStep(mockClients, logger)
    val testState = createTestState()
    
    // When
    val result = step(testState).unsafeRunSync()
    
    // Then
    result shouldBe a[Right[?, ?]]
    val finalState = result.toOption.get
    finalState.finalPlan shouldBe defined
    finalState.completed shouldBe true
    
    val finalPlan = finalState.finalPlan.get
    finalPlan.days should have length 2
    finalPlan.accommodations should have length 1
    finalPlan.summary should include("Budget Information")
    finalPlan.summary should include("Practical Tips")
    finalPlan.htmlContent shouldBe defined
  }

  test("should handle missing proposed plan gracefully") {
    // Given
    val mockClients = createMockClients()
    val step = RealPlanFinalizationStep(mockClients, logger)
    val incompleteState = createTestState().copy(proposedPlan = None)
    
    // When
    val result = step(incompleteState).unsafeRunSync()
    
    // Then
    result shouldBe a[Left[WorkflowError, ?]]
    result.swap.getOrElse(throw new RuntimeException("Expected Left")) shouldBe a[WorkflowError.PlanFinalizationWorkflowError]
    result.swap.getOrElse(throw new RuntimeException("Expected Left")).getMessage should include("Missing proposed plan")
  }

  test("should handle missing travel brief gracefully") {
    // Given
    val mockClients = createMockClients()
    val step = RealPlanFinalizationStep(mockClients, logger)
    val incompleteState = createTestState().copy(travelBrief = None)
    
    // When
    val result = step(incompleteState).unsafeRunSync()
    
    // Then
    result shouldBe a[Left[WorkflowError, ?]]
    result.swap.getOrElse(throw new RuntimeException("Expected Left")) shouldBe a[WorkflowError.PlanFinalizationWorkflowError]
    result.swap.getOrElse(throw new RuntimeException("Expected Left")).getMessage should include("Missing travel brief")
  }

  private def createMockClients(): ConfiguredClients = {
    val mockLLMClient = new MockLLMClient("Default response")
    ConfiguredClients(
      researcherClient = mockLLMClient,
      plannerClient = mockLLMClient,
      researcherOptions = CompletionOptions(),
      plannerOptions = CompletionOptions(),
      plannerSystemMessage = SystemMessage("You are a travel planner"),
      researcherSystemMessage = SystemMessage("You are a travel researcher")
    )
  }

  private def createTestState(): TravelPlanningState = {
    val travelBrief = JourneyTravelBrief(
      from = "New York",
      to = "Paris",
      startDate = LocalDate.of(2024, 6, 1),
      endDate = LocalDate.of(2024, 6, 3),
      transportPreference = None,
      additionalNotes = None
    )

    val traveler = Traveler(
      name = "John Doe",
      interests = List("museums", "food"),
      dietaryRestrictions = List.empty,
      mobilityConsiderations = None
    )

    val activity = Activity(
      time = Some("10:00"),
      name = "Visit Eiffel Tower",
      description = "Iconic landmark visit",
      location = "Paris",
      pointOfInterest = None
    )

    val day = Day(
      date = LocalDate.of(2024, 6, 1),
      locationAndCountry = "Paris, France",
      activities = List(activity),
      notes = Some("First day in Paris")
    )

    val proposedPlan = ProposedTravelPlan(
      days = List(day, day.copy(date = LocalDate.of(2024, 6, 2))),
      summary = "Paris adventure",
      htmlContent = "<html>Plan</html>"
    )

    val accommodation = Stay(
      location = "City Center, Paris",
      checkIn = LocalDate.of(2024, 6, 1),
      checkOut = LocalDate.of(2024, 6, 3),
      accommodationType = AccommodationType.Hotel,
      name = Some("Hotel Paris"),
      bookingLink = None,
      priceRange = Some("$$$")
    )

    TravelPlanningState(
      workflowId = UUID.randomUUID().toString,
      startTime = LocalDateTime.now(),
      travelBrief = Some(travelBrief),
      travelers = List(traveler),
      itineraryIdeas = None,
      poiFindings = None,
      proposedPlan = Some(proposedPlan),
      accommodations = List(accommodation),
      finalPlan = None,
      errors = List.empty,
      completed = false
    )
  }
}

class MockLLMClient(response: String) extends LLMClient {
  override def getContextWindow(): Int = 128000
  
  override def getReserveCompletion(): Int = 4000
  
  override def complete(
    conversation: Conversation, 
    options: CompletionOptions
  ): Either[LLMError, Completion] = {
    Right(Completion(
      id = UUID.randomUUID().toString,
      created = System.currentTimeMillis(),
      content = response,
      model = "gpt-4",
      message = AssistantMessage(response),
      usage = None
    ))
  }
  
  override def streamComplete(
    conversation: Conversation, 
    options: CompletionOptions, 
    onChunk: org.llm4s.llmconnect.model.StreamedChunk => Unit
  ): Either[LLMError, Completion] = {
    // Simple no-op implementation for streaming
    Right(Completion(
      id = UUID.randomUUID().toString,
      created = System.currentTimeMillis(),
      content = response,
      model = "gpt-4",
      message = AssistantMessage(response),
      usage = None
    ))
  }
}
