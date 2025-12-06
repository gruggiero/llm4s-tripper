package io.github.llm4s.tripper.llm

import cats.effect.IO
import io.github.llm4s.tripper.config.{LLMModelConfig, PersonaConfig, TripperConfig}
import org.llm4s.llmconnect.{LLMConnect, LLMClient}
import org.llm4s.llmconnect.config.{OpenAIConfig, ProviderConfig}
import org.llm4s.llmconnect.model.{Conversation, Message}
import org.llm4s.llmconnect.provider.LLMProvider

/**
 * Factory for creating LLM clients with role-specific configurations.
 * Provides type-safe client creation with proper error handling.
 */
object LLMClientFactory {

  /**
   * Create an LLM client for a specific role configuration.
   */
  def createClient(
    modelConfig: LLMModelConfig,
    personaConfig: PersonaConfig
  ): IO[LLMClient] = {
    IO.delay {
      // Validate persona configuration before creating client
      if (personaConfig.role.isEmpty || personaConfig.goal.isEmpty || personaConfig.backstory.isEmpty) {
        throw new LLMClientCreationError(
          "Invalid persona configuration: role, goal, and backstory must be non-empty",
          new IllegalArgumentException("invalid-persona-config")
        )
      }

      val provider: LLMProvider = mapProviderString(modelConfig.provider)
      val config: ProviderConfig = createProviderConfig(modelConfig)
      LLMConnect.getClient(provider, config) match {
        case Right(client) => client
        case Left(err) => throw new LLMClientCreationError(s"Failed to create LLM client: $err", new RuntimeException(err.toString))
      }
    }.handleErrorWith { error =>
      IO.raiseError(LLMClientCreationError(s"Failed to create LLM client: ${error.getMessage}", error))
    }
  }

  /**
   * Create a planner client with strategic planning persona.
   */
  def createPlannerClient(config: TripperConfig): IO[LLMClient] = {
    createClient(config.llm.planner, config.personas.planner)
  }

  /**
   * Create a researcher client with tactical research persona.
   */
  def createResearcherClient(config: TripperConfig): IO[LLMClient] = {
    createClient(config.llm.researcher, config.personas.researcher)
  }

  /**
   * Build a conversation with persona system message and user messages.
   */
  def buildConversation(
    personaConfig: PersonaConfig,
    messages: Seq[Message]
  ): Conversation = {
    val systemMessage = personaConfig.toSystemMessage
    Conversation(systemMessage +: messages)
  }

  /**
   * Map provider string from configuration to LLMProvider sealed trait.
   */
  private def mapProviderString(providerString: String): LLMProvider = {
    providerString.toLowerCase match {
      case "openai"     => LLMProvider.OpenAI
      case "azure"      => LLMProvider.Azure
      case "anthropic"  => LLMProvider.Anthropic
      case "openrouter" => LLMProvider.OpenRouter
      case unsupported => 
        throw new IllegalArgumentException(s"Unsupported LLM provider: $unsupported. Supported providers: openai, azure, anthropic, openrouter")
    }
  }

  /**
   * Create provider configuration based on provider type and model configuration.
   */
  private def createProviderConfig(modelConfig: LLMModelConfig): ProviderConfig = {
    modelConfig.provider.toLowerCase match {
      case "openai"     => createOpenAIConfig(modelConfig)
      case "azure"      => createAzureConfig(modelConfig)
      case "anthropic"  => createAnthropicConfig(modelConfig)
      case "openrouter" => createOpenRouterConfig(modelConfig)
      case unsupported => 
        throw new IllegalArgumentException(s"Unsupported provider for config creation: $unsupported")
    }
  }

  /**
    * Create OpenAI configuration using environment variables.
    */
  private def createOpenAIConfig(modelConfig: LLMModelConfig): OpenAIConfig = {
    try {
      OpenAIConfig.fromEnv(modelConfig.model) match {
        case Right(config) => config
        case Left(err) =>
          throw new LLMClientCreationError(s"Failed to create OpenAI config: $err", new RuntimeException(err.toString))
      }
    } catch {
      case e: IllegalArgumentException =>
        // Sanitize details to avoid leaking env var names/values while preserving original cause
        throw new LLMClientCreationError("Failed to create OpenAI config due to missing or invalid environment configuration", e)
    }
  }

  /**
   * Create Azure configuration (placeholder for future implementation).
   */
  private def createAzureConfig(modelConfig: LLMModelConfig): ProviderConfig = {
    throw new UnsupportedOperationException("Azure provider not yet implemented. Please use OpenAI provider.")
  }

  /**
   * Create Anthropic configuration (placeholder for future implementation).
   */
  private def createAnthropicConfig(modelConfig: LLMModelConfig): ProviderConfig = {
    throw new UnsupportedOperationException("Anthropic provider not yet implemented. Please use OpenAI provider.")
  }

  /**
   * Create OpenRouter configuration (placeholder for future implementation).
   */
  private def createOpenRouterConfig(modelConfig: LLMModelConfig): ProviderConfig = {
    throw new UnsupportedOperationException("OpenRouter provider not yet implemented. Please use OpenAI provider.")
  }
}

/**
 * Error type for LLM client creation failures.
 */
case class LLMClientCreationError(message: String, cause: Throwable) extends Exception(message, cause)
