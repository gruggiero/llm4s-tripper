package io.github.llm4s.tripper.llm

import cats.effect.IO
import io.github.llm4s.tripper.config.TripperConfig
import org.llm4s.llmconnect.LLMClient
import org.llm4s.llmconnect.model.{CompletionOptions, SystemMessage}

/**
 * Container for pre-configured LLM clients and their options.
 * Provides easy access to role-specific clients with their configurations.
 */
final case class ConfiguredClients(
  plannerClient: LLMClient,
  researcherClient: LLMClient,
  plannerOptions: CompletionOptions,
  researcherOptions: CompletionOptions,
  plannerSystemMessage: SystemMessage,
  researcherSystemMessage: SystemMessage
)

/**
 * Factory for creating ConfiguredClients from TripperConfig.
 */
object ConfiguredClients {

  /**
   * Create ConfiguredClients from TripperConfig.
   * This method creates both clients and extracts their options for easy access.
   */
  def fromConfig(config: TripperConfig): IO[ConfiguredClients] = {
    for {
      plannerClient <- LLMClientFactory.createPlannerClient(config)
      researcherClient <- LLMClientFactory.createResearcherClient(config)
    } yield {
      ConfiguredClients(
        plannerClient = plannerClient,
        researcherClient = researcherClient,
        plannerOptions = config.llm.planner.toCompletionOptions,
        researcherOptions = config.llm.researcher.toCompletionOptions,
        plannerSystemMessage = config.personas.planner.toSystemMessage,
        researcherSystemMessage = config.personas.researcher.toSystemMessage
      )
    }
  }

  /**
   * Create ConfiguredClients with default configuration.
   * Useful for testing and development.
   */
  def default: IO[ConfiguredClients] = {
    for {
      config <- io.github.llm4s.tripper.config.ConfigLoader.load
      clients <- fromConfig(config)
    } yield clients
  }
}
