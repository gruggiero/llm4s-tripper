package io.github.llm4s.tripper.workflow

import cats.effect.unsafe.implicits.global
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import java.time.LocalDate

/**
 * Tests for WorkflowFactory.
 * 
 * Validates workflow creation and initial state management.
 */
class WorkflowFactorySpec extends AnyFunSuite with Matchers {

  test("createRealWorkflow should be available as a method") {
    // Simple smoke test to ensure the method exists
    val methods: Array[java.lang.reflect.Method] = WorkflowFactory.getClass.getMethods
    val createMethod: Option[java.lang.reflect.Method] = methods.find(_.getName == "createRealWorkflow")
    
    createMethod shouldBe defined
    createMethod.get.getParameterCount shouldBe 2
  }

  test("createMockWorkflow should be available as a method") {
    val methods: Array[java.lang.reflect.Method] = WorkflowFactory.getClass.getMethods
    val createMethod: Option[java.lang.reflect.Method] = methods.find(_.getName == "createMockWorkflow")
    
    createMethod shouldBe defined
    createMethod.get.getParameterCount shouldBe 1
  }

  test("createMockWorkflow should create workflow with ConfiguredClients") {
    val llmClients: ConfiguredClients = ConfiguredClients.default.unsafeRunSync()
    val workflow = WorkflowFactory.createMockWorkflow(llmClients)
    
    workflow should not be null
  }

  test("createInitialState should create state with travel brief and travelers") {
    val travelBrief: TravelBrief = JourneyTravelBrief(
      from = "New York",
      to = "Paris",
      startDate = LocalDate.now().plusDays(7),
      endDate = LocalDate.now().plusDays(10),
      transportPreference = Some(TransportMode.Flight),
      additionalNotes = Some("Test trip")
    )
    val travelers: List[Traveler] = List(
      Traveler(
        name = "Test Traveler",
        interests = List("culture"),
        dietaryRestrictions = List.empty,
        mobilityConsiderations = None
      )
    )
    
    val state: TravelPlanningState = WorkflowFactory.createInitialState(travelBrief, travelers)
    
    state.travelBrief shouldBe Some(travelBrief)
    state.travelers shouldBe travelers
    state.workflowId should not be empty
    state.completed shouldBe false
    state.errors shouldBe empty
  }
}
