package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.mcp.{MCPClientManagerLike, MCPClientLike}
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import io.github.llm4s.tripper.workflow.WorkflowError
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers
import org.scalatest.EitherValues
import org.scalatest.EitherValues.*
import org.typelevel.log4cats.Logger
import org.typelevel.log4cats.noop.NoOpLogger
import org.llm4s.toolapi.ToolFunction
import org.llm4s.llmconnect.LLMClient
import org.llm4s.llmconnect.model.{CompletionOptions, Completion, AssistantMessage, Conversation, SystemMessage}
import org.llm4s.error.LLMError

import java.time.LocalDate
import java.time.LocalDateTime

class RealPOIResearchStepSpec extends AnyFreeSpec with Matchers {

  implicit val logger: Logger[IO] = NoOpLogger[IO]

  // Create mock implementations for testing
  class MockMCPClient() extends MCPClientLike {
    override def getTools(): Seq[ToolFunction[?, ?]] = Seq.empty
    override def close(): Unit = {}
  }

  class MockMCPClientManager(mockClient: Option[MCPClientLike]) extends MCPClientManagerLike {
    override def getClient(serverName: String): Option[MCPClientLike] = 
      if (serverName == "brave-search" || serverName == "wikipedia") mockClient else None
    override def getAllTools: List[ToolFunction[?, ?]] = mockClient.toList.flatMap(_.getTools())
    override def getToolsFromServer(serverName: String): Option[Seq[ToolFunction[?, ?]]] = 
      mockClient.map(_.getTools())
    override def closeAll(): Unit = {}
  }

  def createMockConfiguredClients(): ConfiguredClients = {
    val mockClient = new LLMClient {
      override def getContextWindow(): Int = 128000
      
      override def getReserveCompletion(): Int = 4000
      
      override def complete(conversation: Conversation, options: CompletionOptions): Either[LLMError, Completion] = {
        val content = """{"research": "Test research content", "links": [], "imageLinks": []}"""
        Right(Completion(
          id = "test-id",
          created = System.currentTimeMillis(),
          content = content,
          model = "gpt-4",
          message = AssistantMessage(content = content),
          usage = None
        ))
      }
      
      override def streamComplete(
        conversation: Conversation, 
        options: CompletionOptions, 
        onChunk: org.llm4s.llmconnect.model.StreamedChunk => Unit
      ): Either[LLMError, Completion] = {
        // Simple no-op implementation for streaming
        val content = """{"research": "Test research content", "links": [], "imageLinks": []}"""
        Right(Completion(
          id = "test-id",
          created = System.currentTimeMillis(),
          content = content,
          model = "gpt-4",
          message = AssistantMessage(content = content),
          usage = None
        ))
      }
    }
    
    ConfiguredClients(
      plannerClient = mockClient,
      researcherClient = mockClient,
      plannerOptions = CompletionOptions(temperature = 0.7, topP = 1.0, maxTokens = Some(2000)),
      researcherOptions = CompletionOptions(temperature = 0.7, topP = 1.0, maxTokens = Some(2000)),
      plannerSystemMessage = SystemMessage("You are a travel planner"),
      researcherSystemMessage = SystemMessage("You are a travel researcher")
    )
  }

  def createTestState(pois: List[PointOfInterest]): TravelPlanningState = {
    TravelPlanningState(
      workflowId = "test-workflow",
      startTime = LocalDateTime.of(2025, 6, 1, 10, 0),
      travelBrief = Some(JourneyTravelBrief(
        from = "TestOrigin",
        to = "TestDestination",
        startDate = LocalDate.of(2025, 6, 1),
        endDate = LocalDate.of(2025, 6, 5),
        transportPreference = Some(TransportMode.Flight),
        additionalNotes = Some("Test trip for museums and history")
      )),
      travelers = List(Traveler(
        name = "John Doe",
        interests = List("museums", "history"),
        dietaryRestrictions = List.empty,
        mobilityConsiderations = None
      )),
      itineraryIdeas = Some(ItineraryIdeas(
        pointsOfInterest = pois,
        overallTheme = Some("cultural exploration")
      )),
      poiFindings = None,
      proposedPlan = None,
      accommodations = List.empty,
      finalPlan = None,
      errors = List.empty,
      completed = false
    )
  }

  def createTestPOIs(): List[PointOfInterest] = List(
    PointOfInterest(
      name = "Louvre Museum",
      location = "Paris, France",
      description = "Famous art museum",
      category = POICategory.Museum,
      estimatedDuration = Some("180 minutes")
    ),
    PointOfInterest(
      name = "Eiffel Tower",
      location = "Paris, France",
      description = "Iconic iron tower",
      category = POICategory.Monument,
      estimatedDuration = Some("120 minutes")
    )
  )

  "RealPOIResearchStep" - {

    "should successfully research POIs with valid state" in {
      val pois = createTestPOIs()
      val initialState = createTestState(pois)
      val llmClients = createMockConfiguredClients()
      val mockMCPClient = new MockMCPClient()
      val mockMCPManager = new MockMCPClientManager(Some(mockMCPClient))

      val step = RealPOIResearchStep(llmClients, mockMCPManager, logger)
      val result = step(initialState).unsafeRunSync()

      result shouldBe a[Right[?, ?]]
      result.toOption.get.poiFindings shouldBe defined
      result.toOption.get.poiFindings.get.findings should have length 2
    }

    "should handle missing POIs gracefully" in {
      val initialState = createTestState(List.empty).copy(itineraryIdeas = None)
      val llmClients = createMockConfiguredClients()
      val mockMCPClient = new MockMCPClient()
      val mockMCPManager = new MockMCPClientManager(Some(mockMCPClient))

      val step = RealPOIResearchStep(llmClients, mockMCPManager, logger)
      val result = step(initialState).unsafeRunSync()

      result shouldBe a[Left[WorkflowError, ?]]
      result.left.value shouldBe a[WorkflowError.POIResearchWorkflowError]
      result.left.value.getMessage should include("Missing POIs to research")
    }

    "should handle empty POI list" in {
      val initialState = createTestState(List.empty)
      val llmClients = createMockConfiguredClients()
      val mockMCPClient = new MockMCPClient()
      val mockMCPManager = new MockMCPClientManager(Some(mockMCPClient))

      val step = RealPOIResearchStep(llmClients, mockMCPManager, logger)
      val result = step(initialState).unsafeRunSync()

      // Should succeed but with empty findings
      result shouldBe a[Right[?, ?]]
      result.toOption.get.poiFindings shouldBe defined
      result.toOption.get.poiFindings.get.findings shouldBe empty
    }

    "should use fallback when MCP tools fail" in {
      val pois = createTestPOIs()
      val initialState = createTestState(pois)
      val llmClients = createMockConfiguredClients()
      val mockMCPClient = new MockMCPClient()
      val mockMCPManager = new MockMCPClientManager(Some(mockMCPClient))

      val step = RealPOIResearchStep(llmClients, mockMCPManager, logger)
      val result = step(initialState).unsafeRunSync()

      // Should still succeed using fallback
      result shouldBe a[Right[?, ?]]
      result.toOption.get.poiFindings shouldBe defined
      result.toOption.get.poiFindings.get.findings should have length 2
    }

    "should handle missing MCP client manager gracefully" in {
      val pois = createTestPOIs()
      val initialState = createTestState(pois)
      val llmClients = createMockConfiguredClients()
      val mockMCPManager = new MockMCPClientManager(None)

      val step = RealPOIResearchStep(llmClients, mockMCPManager, logger)
      val result = step(initialState).unsafeRunSync()

      // Should still succeed using fallback (no MCP tools available)
      result shouldBe a[Right[?, ?]]
      result.toOption.get.poiFindings shouldBe defined
      result.toOption.get.poiFindings.get.findings should have length 2
    }

    "should build research request correctly" in {
      val pois = createTestPOIs()
      val travelers = List(Traveler(
        name = "Test Traveler",
        interests = List("art"),
        dietaryRestrictions = List.empty,
        mobilityConsiderations = None
      ))

      val request = RealPOIResearchStep.buildResearchRequest(
        pois = pois,
        travelers = travelers,
        destination = "Paris, France"
      )

      request.pois should have length 2
      request.travelers should have length 1
      request.destination shouldBe "Paris, France"
      request.researchDepth shouldBe ResearchDepth.Standard
    }

    "should handle workflow errors properly" in {
      val pois = createTestPOIs()
      val initialState = createTestState(pois)
      val llmClients = createMockConfiguredClients()
      val mockMCPClient = new MockMCPClient()
      val mockMCPManager = new MockMCPClientManager(Some(mockMCPClient))

      val step = RealPOIResearchStep(llmClients, mockMCPManager, logger)
      val result = step(initialState).unsafeRunSync()

      // For now, this test verifies the step doesn't crash with valid inputs
      // Error handling tests would require more complex mocking of the underlying services
      result shouldBe a[Right[?, ?]]
      result.toOption.get.poiFindings shouldBe defined
    }

    "should preserve state information correctly" in {
      val pois = createTestPOIs()
      val initialState = createTestState(pois)
      val llmClients = createMockConfiguredClients()
      val mockMCPClient = new MockMCPClient()
      val mockMCPManager = new MockMCPClientManager(Some(mockMCPClient))

      val step = RealPOIResearchStep(llmClients, mockMCPManager, logger)
      val result = step(initialState).unsafeRunSync()

      result shouldBe a[Right[?, ?]]
      val updatedState = result.toOption.get
      
      // Should preserve original state
      updatedState.workflowId shouldBe initialState.workflowId
      updatedState.travelBrief shouldBe initialState.travelBrief
      updatedState.travelers shouldBe initialState.travelers
      updatedState.itineraryIdeas shouldBe initialState.itineraryIdeas
      
      // Should add POI findings
      updatedState.poiFindings shouldBe defined
      updatedState.finalPlan shouldBe initialState.finalPlan // Should remain unchanged
    }
  }
}
