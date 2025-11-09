package io.github.llm4s.tripper.workflow

import io.github.llm4s.tripper.domain.*
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers
import java.time.LocalDate
import java.time.LocalDateTime

class TravelPlanningWorkflowContextSpec extends AnyFreeSpec with Matchers {

  // Test data
  val testWorkflowId = "test-workflow-123"
  val testStartTime = LocalDateTime.of(2025, 11, 8, 10, 0)
  
  val testTravelBrief = JourneyTravelBrief(
    from = "New York",
    to = "Paris",
    startDate = LocalDate.of(2025, 12, 1),
    endDate = LocalDate.of(2025, 12, 7),
    transportPreference = Some(TransportMode.Flight),
    additionalNotes = Some("Romantic getaway")
  )

  val testPOI = PointOfInterest(
    name = "Eiffel Tower",
    location = "Paris, France",
    description = "Iconic iron lattice tower",
    category = POICategory.Monument,
    estimatedDuration = Some("2 hours")
  )

  val testItineraryIdeas = ItineraryIdeas(
    pointsOfInterest = List(testPOI),
    overallTheme = Some("Romantic Parisian Experience")
  )

  val testResearchedPOI = ResearchedPointOfInterest(
    pointOfInterest = testPOI,
    research = "The Eiffel Tower was built in 1889 and offers stunning views of Paris.",
    links = List(InternetResource("https://www.toureiffel.paris", Some("Official Site"), None)),
    imageLinks = List(InternetResource("https://example.com/eiffel.jpg", None, None))
  )

  val testPOIFindings = PointOfInterestFindings(
    findings = List(testResearchedPOI)
  )

  val testActivity = Activity(
    time = Some("10:00"),
    name = "Visit Eiffel Tower",
    description = "Morning visit to the iconic tower",
    location = "Paris, France",
    pointOfInterest = Some(testPOI)
  )

  val testDay = Day(
    date = LocalDate.of(2025, 12, 1),
    locationAndCountry = "Paris, France",
    activities = List(testActivity),
    notes = Some("First day in Paris")
  )

  val testProposedPlan = ProposedTravelPlan(
    days = List(testDay),
    summary = "A romantic 6-day trip to Paris",
    htmlContent = "<html><body><h1>Paris Trip</h1></body></html>"
  )

  val testAccommodation = Stay(
    location = "Paris, France",
    checkIn = LocalDate.of(2025, 12, 1),
    checkOut = LocalDate.of(2025, 12, 7),
    accommodationType = AccommodationType.Hotel,
    name = Some("Hotel Romance"),
    bookingLink = Some("https://hotel-romance.com"),
    priceRange = Some("$$$")
  )

  val testFinalPlan = TravelPlan(
    days = List(testDay),
    accommodations = List(testAccommodation),
    summary = "A romantic 6-day trip to Paris with hotel accommodation",
    htmlContent = Some("<html><body><h1>Complete Paris Trip</h1></body></html>")
  )

  "TravelPlanningWorkflowContext" - {

    "initialState" - {
      "should create a valid initial state" in {
        val state = TravelPlanningWorkflowContext.initialState(testWorkflowId)
        
        state.workflowId shouldBe testWorkflowId
        state.startTime shouldBe a[LocalDateTime]
        state.travelBrief shouldBe None
        state.itineraryIdeas shouldBe None
        state.poiFindings shouldBe None
        state.proposedPlan shouldBe None
        state.accommodations shouldBe List.empty
        state.finalPlan shouldBe None
        state.errors shouldBe List.empty
        state.completed shouldBe false
      }

      "should generate unique workflow IDs" in {
        val state1 = TravelPlanningWorkflowContext.initialState("wf-1")
        val state2 = TravelPlanningWorkflowContext.initialState("wf-2")
        
        state1.workflowId should not be state2.workflowId
      }
    }

    "applyEvent" - {

      "UserConfirmed event" - {
        "should set travel brief and clear errors" in {
          val initialState = TravelPlanningWorkflowContext.initialState(testWorkflowId)
            .copy(errors = List("previous error"))
          
          val newState = TravelPlanningWorkflowContext.applyEvent(
            initialState, 
            TravelPlanningWorkflowContext.Event.UserConfirmed(testTravelBrief, confirmed = true)
          )
          
          newState.travelBrief shouldBe Some(testTravelBrief)
          newState.errors shouldBe List.empty
          newState.workflowId shouldBe testWorkflowId
        }
      }

      "POIsDiscovered event" - {
        "should set itinerary ideas" in {
          val state = TravelPlanningWorkflowContext.initialState(testWorkflowId)
          
          val newState = TravelPlanningWorkflowContext.applyEvent(
            state,
            TravelPlanningWorkflowContext.Event.POIsDiscovered(testItineraryIdeas)
          )
          
          newState.itineraryIdeas shouldBe Some(testItineraryIdeas)
          newState.travelBrief shouldBe None // Unchanged
        }
      }

      "AllPOIsResearched event" - {
        "should set POI findings" in {
          val state = TravelPlanningWorkflowContext.initialState(testWorkflowId)
          
          val newState = TravelPlanningWorkflowContext.applyEvent(
            state,
            TravelPlanningWorkflowContext.Event.AllPOIsResearched(testPOIFindings)
          )
          
          newState.poiFindings shouldBe Some(testPOIFindings)
        }
      }

      "PlanProposed event" - {
        "should set proposed plan" in {
          val state = TravelPlanningWorkflowContext.initialState(testWorkflowId)
          
          val newState = TravelPlanningWorkflowContext.applyEvent(
            state,
            TravelPlanningWorkflowContext.Event.PlanProposed(testProposedPlan)
          )
          
          newState.proposedPlan shouldBe Some(testProposedPlan)
        }
      }

      "AccommodationsFound event" - {
        "should set accommodations" in {
          val state = TravelPlanningWorkflowContext.initialState(testWorkflowId)
          
          val newState = TravelPlanningWorkflowContext.applyEvent(
            state,
            TravelPlanningWorkflowContext.Event.AccommodationsFound(List(testAccommodation))
          )
          
          newState.accommodations shouldBe List(testAccommodation)
        }
      }

      "PlanFinalized event" - {
        "should set final plan and mark as completed" in {
          val state = TravelPlanningWorkflowContext.initialState(testWorkflowId)
          
          val newState = TravelPlanningWorkflowContext.applyEvent(
            state,
            TravelPlanningWorkflowContext.Event.PlanFinalized(testFinalPlan)
          )
          
          newState.finalPlan shouldBe Some(testFinalPlan)
          newState.completed shouldBe true
        }
      }

      "ErrorOccurred event" - {
        "should add error to errors list" in {
          val state = TravelPlanningWorkflowContext.initialState(testWorkflowId)
            .copy(errors = List("first error"))
          
          val newState = TravelPlanningWorkflowContext.applyEvent(
            state,
            TravelPlanningWorkflowContext.Event.ErrorOccurred("second error")
          )
          
          newState.errors shouldBe List("second error", "first error")
        }
      }

      "WorkflowReset event" - {
        "should reset state while preserving workflow ID and start time" in {
          val fullState = TravelPlanningWorkflowContext.TravelPlanningState(
            workflowId = testWorkflowId,
            startTime = testStartTime,
            travelBrief = Some(testTravelBrief),
            travelers = List.empty,
            itineraryIdeas = Some(testItineraryIdeas),
            poiFindings = Some(testPOIFindings),
            proposedPlan = Some(testProposedPlan),
            accommodations = List(testAccommodation),
            finalPlan = Some(testFinalPlan),
            errors = List.empty,
            completed = true
          )
          
          val newState = TravelPlanningWorkflowContext.applyEvent(
            fullState,
            TravelPlanningWorkflowContext.Event.WorkflowReset("user request")
          )
          
          newState.workflowId shouldBe testWorkflowId
          newState.startTime shouldBe testStartTime
          newState.travelBrief shouldBe None
          newState.itineraryIdeas shouldBe None
          newState.poiFindings shouldBe None
          newState.proposedPlan shouldBe None
          newState.accommodations shouldBe List.empty
          newState.finalPlan shouldBe None
          newState.errors shouldBe List("Workflow reset: user request")
          newState.completed shouldBe false
        }
      }
    }

    "Utility methods" - {

      "isCompleted" - {
        "should return true when final plan is set and completed flag is true" in {
          val completedState = TravelPlanningWorkflowContext.initialState(testWorkflowId)
            .copy(finalPlan = Some(testFinalPlan), completed = true)
          
          TravelPlanningWorkflowContext.isCompleted(completedState) shouldBe true
        }

        "should return false when final plan is not set" in {
          val incompleteState = TravelPlanningWorkflowContext.initialState(testWorkflowId)
            .copy(completed = true) // completed flag true but no final plan
          
          TravelPlanningWorkflowContext.isCompleted(incompleteState) shouldBe false
        }

        "should return false when completed flag is false" in {
          val incompleteState = TravelPlanningWorkflowContext.initialState(testWorkflowId)
            .copy(finalPlan = Some(testFinalPlan), completed = false)
          
          TravelPlanningWorkflowContext.isCompleted(incompleteState) shouldBe false
        }
      }

      "hasErrors" - {
        "should return true when errors list is not empty" in {
          val errorState = TravelPlanningWorkflowContext.initialState(testWorkflowId)
            .copy(errors = List("some error"))
          
          TravelPlanningWorkflowContext.hasErrors(errorState) shouldBe true
        }

        "should return false when errors list is empty" in {
          val cleanState = TravelPlanningWorkflowContext.initialState(testWorkflowId)
          
          TravelPlanningWorkflowContext.hasErrors(cleanState) shouldBe false
        }
      }

      "getProgress" - {
        "should return 0% for initial state" in {
          val initialState = TravelPlanningWorkflowContext.initialState(testWorkflowId)
          
          val progress = TravelPlanningWorkflowContext.getProgress(initialState)
          progress shouldBe 0.0
        }

        "should return correct percentage for partial states" in {
          val partialState = TravelPlanningWorkflowContext.initialState(testWorkflowId)
            .copy(
              travelBrief = Some(testTravelBrief),
              itineraryIdeas = Some(testItineraryIdeas),
              poiFindings = Some(testPOIFindings)
            )
          
          val progress = TravelPlanningWorkflowContext.getProgress(partialState)
          progress shouldBe 50.0 +- 0.1 // 3 out of 6 steps
        }

        "should return 100% for completed state" in {
          val completedState = TravelPlanningWorkflowContext.initialState(testWorkflowId)
            .copy(
              travelBrief = Some(testTravelBrief),
              itineraryIdeas = Some(testItineraryIdeas),
              poiFindings = Some(testPOIFindings),
              proposedPlan = Some(testProposedPlan),
              accommodations = List(testAccommodation),
              finalPlan = Some(testFinalPlan)
            )
          
          val progress = TravelPlanningWorkflowContext.getProgress(completedState)
          progress shouldBe 100.0
        }
      }
    }

    "Integration tests" - {

      "should handle complete workflow progression" in {
        val context = TravelPlanningWorkflowContext
        var state = context.initialState(testWorkflowId)
        
        // Progress through all workflow steps
        state = context.applyEvent(state, context.Event.UserConfirmed(testTravelBrief, confirmed = true))
        state = context.applyEvent(state, context.Event.POIsDiscovered(testItineraryIdeas))
        state = context.applyEvent(state, context.Event.AllPOIsResearched(testPOIFindings))
        state = context.applyEvent(state, context.Event.PlanProposed(testProposedPlan))
        state = context.applyEvent(state, context.Event.AccommodationsFound(List(testAccommodation)))
        state = context.applyEvent(state, context.Event.PlanFinalized(testFinalPlan))
        
        // Verify final state
        context.isCompleted(state) shouldBe true
        context.hasErrors(state) shouldBe false
        context.getProgress(state) shouldBe 100.0
        
        state.travelBrief shouldBe Some(testTravelBrief)
        state.itineraryIdeas shouldBe Some(testItineraryIdeas)
        state.poiFindings shouldBe Some(testPOIFindings)
        state.proposedPlan shouldBe Some(testProposedPlan)
        state.accommodations shouldBe List(testAccommodation)
        state.finalPlan shouldBe Some(testFinalPlan)
        state.completed shouldBe true
      }

      "should handle workflow with errors" in {
        val context = TravelPlanningWorkflowContext
        var state = context.initialState(testWorkflowId)
        
        // Add some errors during progression
        state = context.applyEvent(state, context.Event.UserConfirmed(testTravelBrief, confirmed = true))
        state = context.applyEvent(state, context.Event.ErrorOccurred("POI discovery failed"))
        state = context.applyEvent(state, context.Event.POIsDiscovered(testItineraryIdeas))
        state = context.applyEvent(state, context.Event.ErrorOccurred("Research incomplete"))
        
        context.hasErrors(state) shouldBe true
        state.errors should have length 2
        state.errors should contain("POI discovery failed")
        state.errors should contain("Research incomplete")
        
        // Should still have progressed data
        state.travelBrief shouldBe Some(testTravelBrief)
        state.itineraryIdeas shouldBe Some(testItineraryIdeas)
      }

      "should handle workflow reset and recovery" in {
        val context = TravelPlanningWorkflowContext
        var state = context.initialState(testWorkflowId)
        
        // Progress partially
        state = context.applyEvent(state, context.Event.UserConfirmed(testTravelBrief, confirmed = true))
        state = context.applyEvent(state, context.Event.POIsDiscovered(testItineraryIdeas))
        state = context.applyEvent(state, context.Event.ErrorOccurred("Something went wrong"))
        
        // Reset workflow
        state = context.applyEvent(state, context.Event.WorkflowReset("recovery"))
        
        // Verify reset state
        state.travelBrief shouldBe None
        state.itineraryIdeas shouldBe None
        state.errors shouldBe List("Workflow reset: recovery")
        state.completed shouldBe false
        
        // Should be able to progress again
        state = context.applyEvent(state, context.Event.UserConfirmed(testTravelBrief, confirmed = true))
        state.travelBrief shouldBe Some(testTravelBrief)
      }
    }

    "Type aliases" - {
      "should provide working type aliases" in {
        // These should compile without issues
        val _: TravelPlanningWorkflowContext.WIO[String, Nothing, TravelPlanningWorkflowContext.State] = null
        val _: TravelPlanningWorkflowContext.Initial = null
        val _: TravelPlanningWorkflowContext.Draft = null
        
        succeed
      }
    }
  }
}
