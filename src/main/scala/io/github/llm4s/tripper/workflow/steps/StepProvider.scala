package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.mcp.MCPClientManagerLike
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import org.typelevel.log4cats.Logger

/**
 * Provides step implementations based on execution mode.
 * This is the single abstraction point for switching between real and mock data.
 */
trait StepProvider {
  def poiDiscoveryStep: WIO[State, POIDiscoveryError, State]
  def poiResearchStep: WIO[State, POIResearchError, State]
  def travelPlanGenerationStep: WIO[State, TravelPlanGenerationError, State]
  def accommodationDiscoveryStep: WIO[State, AccommodationDiscoveryError, State]
  def planFinalizationStep: WIO[State, PlanFinalizationError, State]
}

object StepProvider {

  /**
   * Create a StepProvider that uses REAL MCP tools and LLM.
   * This is the DEFAULT production mode.
   */
  def real(
    mcpClientManager: MCPClientManagerLike,
    llmClients: ConfiguredClients,
    logger: Logger[IO]
  ): StepProvider = new StepProvider {
    
    override def poiDiscoveryStep: WIO[State, POIDiscoveryError, State] = 
      RealPOIDiscoveryWIOStep.discoverPOIs(mcpClientManager, logger)
    
    override def poiResearchStep: WIO[State, POIResearchError, State] = 
      RealPOIResearchWIOStep.researchPOIs(llmClients, mcpClientManager, logger)
    
    override def travelPlanGenerationStep: WIO[State, TravelPlanGenerationError, State] = 
      RealTravelPlanGenerationWIOStep.generatePlan(llmClients, logger)
    
    override def accommodationDiscoveryStep: WIO[State, AccommodationDiscoveryError, State] = 
      RealAccommodationDiscoveryWIOStep.findAccommodations(mcpClientManager, logger)
    
    override def planFinalizationStep: WIO[State, PlanFinalizationError, State] = 
      RealPlanFinalizationWIOStep.finalizePlan(llmClients, logger)
  }

  /**
   * Create a StepProvider that uses MOCK data.
   * Used when --useMockData flag is provided.
   */
  def mock(llmClients: ConfiguredClients): StepProvider = new StepProvider {
    
    override def poiDiscoveryStep: WIO[State, POIDiscoveryError, State] = 
      POIDiscoveryStep.discoverPOIs(llmClients)
    
    override def poiResearchStep: WIO[State, POIResearchError, State] = 
      POIResearchStep.researchPOIs(llmClients)
    
    override def travelPlanGenerationStep: WIO[State, TravelPlanGenerationError, State] = 
      TravelPlanGenerationStep.generateTravelPlan(llmClients)
    
    override def accommodationDiscoveryStep: WIO[State, AccommodationDiscoveryError, State] = 
      // Simple mock accommodation discovery that doesn't require MCPToolRegistry
      WIO.runIO[State] { (_: State) =>
        IO.pure(Event.AccommodationsFound(List(
          Stay(
            location = "Paris, France",
            checkIn = java.time.LocalDate.now().plusDays(1),
            checkOut = java.time.LocalDate.now().plusDays(3),
            accommodationType = AccommodationType.Hotel,
            name = Some("Mock Hotel Paris"),
            bookingLink = Some("https://mock-hotel.com/booking"),
            priceRange = Some("$150-200/night")
          )
        )))
      }.handleEventWithError { (state, event) =>
        event match {
          case Event.AccommodationsFound(accommodations) =>
            Right(state.copy(accommodations = accommodations))
        }
      }.named("Mock Accommodation Discovery")
    
    override def planFinalizationStep: WIO[State, PlanFinalizationError, State] = 
      PlanFinalizationStep.finalizePlan(llmClients)
  }
}
