package io.github.llm4s.tripper.logging

import cats.effect.Sync
import cats.syntax.functor._
import org.typelevel.log4cats.Logger
import org.typelevel.log4cats.slf4j.Slf4jLogger

/**
 * Type-safe logging wrapper using log4cats with functional programming principles.
 * Provides factory methods for different components in the travel planning system.
 */
object TripperLogger {

  /**
   * Create a logger for the configuration component.
   */
  def forConfig[F[_]: Sync]: F[Logger[F]] = {
    Slf4jLogger.create[F].widen[Logger[F]]
  }

  /**
   * Create a logger for the LLM client component.
   */
  def forLLM[F[_]: Sync]: F[Logger[F]] = {
    Slf4jLogger.create[F].widen[Logger[F]]
  }

  /**
   * Create a logger for the workflow component.
   */
  def forWorkflow[F[_]: Sync]: F[Logger[F]] = {
    Slf4jLogger.create[F].widen[Logger[F]]
  }

  /**
   * Create a logger for the agent component.
   */
  def forAgent[F[_]: Sync]: F[Logger[F]] = {
    Slf4jLogger.create[F].widen[Logger[F]]
  }

  /**
   * Create a generic logger with a specific name.
   */
  def named[F[_]: Sync](name: String): F[Logger[F]] = {
    // Use name parameter to avoid unused warning and for future extensibility
    val _ = name // Placeholder for future named logger implementation
    Slf4jLogger.create[F].widen[Logger[F]]
  }

  /**
   * Create a logger for a specific class.
   */
  def forClass[F[_]: Sync](cls: Class[?]): F[Logger[F]] = {
    // Use cls parameter to avoid unused warning and for future extensibility
    val _ = cls // Placeholder for future class-specific logger implementation
    Slf4jLogger.create[F].widen[Logger[F]]
  }
}

/**
 * Extension methods to provide structured logging capabilities.
 */
extension [F[_]](logger: Logger[F]) {

  /**
   * Log configuration loading with context.
   */
  def configLoaded(source: String): F[Unit] = {
    logger.info(s"Configuration loaded from $source")
  }

  /**
   * Log LLM client creation with provider and model.
   */
  def llmClientCreated(provider: String, model: String): F[Unit] = {
    logger.info(s"LLM client created: provider=$provider, model=$model")
  }

  /**
   * Log LLM completion with metadata.
   */
  def llmCompletion(
    provider: String, 
    model: String, 
    promptTokens: Int, 
    completionTokens: Int
  ): F[Unit] = {
    logger.debug(s"LLM completion: provider=$provider, model=$model, promptTokens=$promptTokens, completionTokens=$completionTokens")
  }

  /**
   * Log workflow step start.
   */
  def workflowStepStarted(workflowId: String, stepName: String): F[Unit] = {
    logger.info(s"Workflow step started: workflowId=$workflowId, step=$stepName")
  }

  /**
   * Log workflow step completion.
   */
  def workflowStepCompleted(workflowId: String, stepName: String, durationMs: Long): F[Unit] = {
    logger.info(s"Workflow step completed: workflowId=$workflowId, step=$stepName, duration=${durationMs}ms")
  }

  /**
   * Log workflow step failure.
   */
  def workflowStepFailed(workflowId: String, stepName: String, error: Throwable): F[Unit] = {
    logger.error(error)(s"Workflow step failed: workflowId=$workflowId, step=$stepName")
  }

  /**
   * Log POI discovery results.
   */
  def poisDiscovered(count: Int, location: String): F[Unit] = {
    logger.info(s"POIs discovered: count=$count, location=$location")
  }

  /**
   * Log travel plan generation.
   */
  def travelPlanGenerated(days: Int, activities: Int): F[Unit] = {
    logger.info(s"Travel plan generated: days=$days, activities=$activities")
  }
}
