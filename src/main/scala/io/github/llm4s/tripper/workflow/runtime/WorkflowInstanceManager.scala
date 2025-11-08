package io.github.llm4s.tripper.workflow.runtime

import cats.effect.IO
import cats.effect.kernel.Ref
import io.github.llm4s.tripper.logging.TripperLogger
import org.typelevel.log4cats.Logger
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext
import workflows4s.runtime.*

import java.time.Instant
import scala.collection.immutable.Map

/**
 * Manages the lifecycle of workflow instances with proper cleanup and tracking.
 * Provides centralized instance management with event sourcing capabilities.
 */
final case class WorkflowInstanceManager(
  runtime: WorkflowRuntime[IO, TravelPlanningWorkflowContext.Ctx],
  instancesRef: Ref[IO, Map[String, ManagedInstance]]
) {

  /**
   * Create a new managed workflow instance.
   */
  def createInstance(
    instanceId: String
  ): IO[ManagedInstance] = {
    for {
      logger <- WorkflowInstanceManager.logger
      _ <- logger.info(s"Creating managed workflow instance: $instanceId")
      
      // Create the underlying workflow instance
      instance <- runtime.createInstance(instanceId)
      
      // Create managed wrapper with metadata
      managedInstance <- IO.pure(
        ManagedInstance(
          instance = instance,
          instanceId = instanceId,
          createdAt = Instant.now(),
          lastAccessedAt = Instant.now(),
          status = InstanceStatus.Active
        )
      )
      
      // Store in the instances map
      _ <- instancesRef.update(_.updated(instanceId, managedInstance))
      
      _ <- logger.info(s"Successfully created managed instance: $instanceId")
    } yield managedInstance
  }

  /**
   * Get a managed instance by ID.
   */
  def getInstance(instanceId: String): IO[Option[ManagedInstance]] = {
    for {
      instances <- instancesRef.get
      managedInstance = instances.get(instanceId)
      
      // Update last accessed time if found and return updated instance
      result <- managedInstance match {
        case Some(mi) => 
          val updatedInstance = mi.copy(lastAccessedAt = Instant.now())
          instancesRef.update(_.updated(instanceId, updatedInstance)) *>
          IO.pure(Some(updatedInstance))
        case None => IO.pure(None)
      }
    } yield result
  }

  /**
   * List all managed instances.
   */
  def listInstances(): IO[List[ManagedInstance]] = {
    instancesRef.get.map(_.values.toList)
  }

  /**
   * Stop a managed instance (mark as inactive).
   */
  def stopInstance(instanceId: String): IO[Boolean] = {
    for {
      logger <- WorkflowInstanceManager.logger
      instances <- instancesRef.get
      
      result <- instances.get(instanceId) match {
        case Some(mi) =>
          val updatedInstance = mi.copy(status = InstanceStatus.Stopped, stoppedAt = Some(Instant.now()))
          instancesRef.update(_.updated(instanceId, updatedInstance)) *>
          logger.info(s"Stopped managed instance: $instanceId") *>
          IO.pure(true)
        case None =>
          logger.warn(s"Attempted to stop non-existent instance: $instanceId") *>
          IO.pure(false)
      }
    } yield result
  }

  /**
   * Delete a managed instance completely.
   */
  def deleteInstance(instanceId: String): IO[Boolean] = {
    for {
      logger <- WorkflowInstanceManager.logger
      instances <- instancesRef.get
      
      result <- instances.get(instanceId) match {
        case Some(_) =>
          instancesRef.update(_.removed(instanceId)) *>
          logger.info(s"Deleted managed instance: $instanceId") *>
          IO.pure(true)
        case None =>
          logger.warn(s"Attempted to delete non-existent instance: $instanceId") *>
          IO.pure(false)
      }
    } yield result
  }

  /**
   * Clean up inactive instances older than specified duration.
   */
  def cleanupInactiveInstances(olderThan: java.time.Duration): IO[Int] = {
    for {
      logger <- WorkflowInstanceManager.logger
      instances <- instancesRef.get
      cutoffTime = Instant.now().minus(olderThan)
      
      inactiveInstances = instances.values.filter { mi =>
        mi.status == InstanceStatus.Stopped && 
        mi.stoppedAt.exists(_.isBefore(cutoffTime))
      }
      
      _ <- instancesRef.update { current =>
        inactiveInstances.foldLeft(current) { case (acc, mi) =>
          acc.removed(mi.instanceId)
        }
      }
      
      _ <- logger.info(s"Cleaned up ${inactiveInstances.size} inactive instances")
    } yield inactiveInstances.size
  }

  /**
   * Get instance statistics.
   */
  def getStatistics(): IO[InstanceStatistics] = {
    instancesRef.get.map { instances =>
      val activeCount = instances.values.count(_.status == InstanceStatus.Active)
      val stoppedCount = instances.values.count(_.status == InstanceStatus.Stopped)
      
      InstanceStatistics(
        totalInstances = instances.size,
        activeInstances = activeCount,
        stoppedInstances = stoppedCount
      )
    }
  }
}

/**
 * Companion object for creating WorkflowInstanceManager instances.
 */
object WorkflowInstanceManager {
  
  private val logger: IO[Logger[IO]] = TripperLogger.forWorkflow[IO]

  /**
   * Create a new WorkflowInstanceManager with the given runtime.
   */
  def create(runtime: WorkflowRuntime[IO, TravelPlanningWorkflowContext.Ctx]): IO[WorkflowInstanceManager] = {
    for {
      instancesRef <- Ref.of[IO, Map[String, ManagedInstance]](Map.empty)
      
      _ <- logger.flatMap(_.info("Created WorkflowInstanceManager"))
    } yield WorkflowInstanceManager(runtime, instancesRef)
  }

  /**
   * Create a manager with a test runtime.
   */
  def createTestManager(
    workflow: workflows4s.wio.WIO.Initial[TravelPlanningWorkflowContext.Ctx],
    initialState: TravelPlanningWorkflowContext.State
  ): IO[WorkflowInstanceManager] = {
    for {
      runtime <- WorkflowRuntimeFactory.createTestRuntime(workflow, initialState)
      manager <- create(runtime)
    } yield manager
  }
}

/**
 * A managed workflow instance with lifecycle metadata.
 */
final case class ManagedInstance(
  instance: WorkflowInstance[IO, TravelPlanningWorkflowContext.State],
  instanceId: String,
  createdAt: Instant,
  lastAccessedAt: Instant,
  status: InstanceStatus,
  stoppedAt: Option[Instant] = None
)

/**
 * Instance status enumeration.
 */
sealed trait InstanceStatus
object InstanceStatus {
  case object Active extends InstanceStatus
  case object Stopped extends InstanceStatus
}

/**
 * Statistics about managed instances.
 */
final case class InstanceStatistics(
  totalInstances: Int,
  activeInstances: Int,
  stoppedInstances: Int
)
