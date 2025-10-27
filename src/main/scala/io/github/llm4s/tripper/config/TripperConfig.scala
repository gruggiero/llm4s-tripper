package io.github.llm4s.tripper.config

import scala.concurrent.duration.FiniteDuration

/**
 * Configuration for the tripper application.
 */
final case class TripperConfig(
  llm: LLMConfig,
  workflow: WorkflowConfig,
  output: OutputConfig,
  budget: BudgetConfig
)

/**
 * LLM configuration for different roles.
 */
final case class LLMConfig(
  planner: LLMModelConfig,
  researcher: LLMModelConfig
)

/**
 * Configuration for a specific LLM model.
 */
final case class LLMModelConfig(
  provider: String,
  model: String,
  temperature: Double,
  maxTokens: Int
)

/**
 * Workflow execution configuration.
 */
final case class WorkflowConfig(
  maxConcurrency: Int,
  timeout: FiniteDuration
)

/**
 * Output formatting configuration.
 */
final case class OutputConfig(
  wordCount: Int,
  imageWidth: Int
)

/**
 * Budget and cost control configuration.
 */
final case class BudgetConfig(
  maxTokensPerRequest: Int,
  confirmationThreshold: Double
)

/**
 * OpenAI-specific configuration.
 */
final case class OpenAIConfig(
  apiKey: String,
  baseUrl: String
)
