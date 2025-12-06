package io.github.llm4s.tripper.config

import org.llm4s.llmconnect.model.{CompletionOptions, SystemMessage}
import pureconfig.ConfigReader

import scala.concurrent.duration.{FiniteDuration, DurationInt}

/**
 * Configuration for the tripper application.
 */
final case class TripperConfig(
  llm: LLMConfig,
  personas: PersonasConfig,
  workflow: WorkflowConfig,
  output: OutputConfig,
  budget: BudgetConfig
) derives ConfigReader

/**
 * LLM configuration for different roles.
 */
final case class LLMConfig(
  planner: LLMModelConfig,
  researcher: LLMModelConfig
) derives ConfigReader

/**
 * Configuration for a specific LLM model.
 */
final case class LLMModelConfig(
  provider: String,
  model: String,
  temperature: Double,
  maxTokens: Int,
  timeout: FiniteDuration = 30.seconds
) derives ConfigReader {
  
  /**
   * Convert to llm4s CompletionOptions.
   */
  def toCompletionOptions: CompletionOptions = {
    CompletionOptions(
      temperature = temperature,
      topP = 1.0,
      maxTokens = Some(maxTokens),
      presencePenalty = 0.0,
      frequencyPenalty = 0.0,
      tools = Seq.empty
    )
  }
  
  /**
   * Convert to environment variable format expected by llm4s.
   */
  def toLLMModelEnv: String = s"$provider/$model"
}

/**
 * Persona configuration for LLM roles.
 */
final case class PersonasConfig(
  planner: PersonaConfig,
  researcher: PersonaConfig
) derives ConfigReader

/**
 * Individual persona configuration with role, goal, and backstory.
 */
final case class PersonaConfig(
  role: String,
  goal: String,
  backstory: String
) derives ConfigReader {
  
  /**
   * Convert to llm4s SystemMessage with formatted persona prompt.
   */
  def toSystemMessage: SystemMessage = {
    val content = s"""Role: $role
                    |
                    |Goal: $goal
                    |
                    |Backstory: $backstory""".stripMargin
    SystemMessage(content)
  }
}

/**
 * Workflow execution configuration.
 */
final case class WorkflowConfig(
  maxConcurrency: Int,
  timeout: FiniteDuration
) derives ConfigReader

/**
 * Output formatting configuration.
 */
final case class OutputConfig(
  wordCount: Int,
  imageWidth: Int
) derives ConfigReader

/**
 * Budget and cost control configuration.
 */
final case class BudgetConfig(
  maxTokensPerRequest: Int,
  confirmationThreshold: Double
) derives ConfigReader

/**
 * OpenAI-specific configuration.
 */
final case class OpenAIConfig(
  apiKey: String,
  baseUrl: String
) derives ConfigReader

/**
 * MCP server configuration.
 */
final case class MCPConfig(
  timeout: FiniteDuration,
  enabledServers: String
) derives ConfigReader

final case class MCPToolsRateLimits(
  braveWebSearch: ToolRateLimit,
  searchWikipedia: ToolRateLimit
) derives ConfigReader

final case class ToolRateLimit(
  minInterval: FiniteDuration
) derives ConfigReader

/**
 * API keys configuration for MCP servers.
 */
final case class APIKeysConfig(
  googleMaps: Option[String],
  braveSearch: Option[String],
  github: Option[String]
) derives ConfigReader
