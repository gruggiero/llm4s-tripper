package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import cats.syntax.all._
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.logging.TripperLogger

import java.time.LocalDate

/**
 * Validator for travel plans ensuring structure and content quality.
 * Implements validation rules for date coverage, activity distribution,
 * POI incorporation, and basic geographic consistency.
 */
object PlanValidator {

  /**
   * Validate a proposed travel plan against all success criteria.
   * 
   * @param plan The proposed travel plan to validate
   * @param travelBrief The original travel brief for reference
   * @param poiFindings The POI research findings to check incorporation
   * @return IO containing either validation error or unit if valid
   */
  def validatePlan(
    plan: ProposedTravelPlan,
    travelBrief: TravelBrief,
    poiFindings: PointOfInterestFindings
  ): IO[Either[String, Unit]] = {
    for {
      logger <- TripperLogger.forWorkflow[IO]
      _ <- logger.debug("Starting travel plan validation")
      
      // Validate date coverage
      _ <- validateDateCoverage(plan, travelBrief)
      
      // Validate activity distribution
      _ <- validateActivityDistribution(plan)
      
      // Validate POI incorporation
      _ <- validatePOIIncorporation(plan, poiFindings)
      
      // Validate basic geographic consistency
      _ <- validateGeographicConsistency(plan)
      
      // Validate plan structure
      _ <- validatePlanStructure(plan)
      
      _ <- logger.debug("Travel plan validation completed successfully")
      
    } yield Right(())
  }.handleErrorWith { error =>
    TripperLogger.forWorkflow[IO].flatMap { logger =>
      logger.error(s"Plan validation failed: ${error.getMessage}") *>
      IO.pure(Left(s"Plan validation failed: ${error.getMessage}"))
    }
  }

  /**
   * Validate that the plan covers all travel dates.
   */
  private def validateDateCoverage(
    plan: ProposedTravelPlan,
    travelBrief: TravelBrief
  ): IO[Unit] = {
    val expectedDates = generateDateRange(travelBrief.startDate, travelBrief.endDate)
    val actualDates = plan.days.map(_.date).toSet
    
    val missingDates = expectedDates.filterNot(actualDates.contains)
    val extraDates = actualDates.filterNot(expectedDates.contains)
    
    if (missingDates.nonEmpty) {
      IO.raiseError(new RuntimeException(
        s"Plan is missing dates: ${missingDates.map(_.toString).mkString(", ")}"
      ))
    } else if (extraDates.nonEmpty) {
      IO.raiseError(new RuntimeException(
        s"Plan includes extra dates: ${extraDates.map(_.toString).mkString(", ")}"
      ))
    } else {
      IO.unit
    }
  }

  /**
   * Validate that activities are distributed reasonably across days.
   */
  private def validateActivityDistribution(plan: ProposedTravelPlan): IO[Unit] = {
    for {
      // Validate individual day activity counts
      _ <- plan.days.zipWithIndex.traverse_ { case (day, index) =>
        val activityCount = day.activities.length
        
        if (activityCount < 1) {
          IO.raiseError(new RuntimeException(
            s"Day ${index + 1} (${day.date}) has no activities"
          ))
        } else if (activityCount > 6) {
          IO.raiseError(new RuntimeException(
            s"Day ${index + 1} (${day.date}) has too many activities: $activityCount (recommended: 2-4)"
          ))
        } else {
          IO.unit
        }
      }
      
      // Check overall balance
      totalActivities = plan.days.map(_.activities.length).sum
      daysCount = plan.days.length
      avgActivities = totalActivities.toDouble / daysCount
      
      _ <- if (avgActivities < 1.5) {
        IO.raiseError(new RuntimeException(
          s"Plan has too few activities on average: $avgActivities per day (recommended: 2-4)"
        ))
      } else if (avgActivities > 5.0) {
        IO.raiseError(new RuntimeException(
          s"Plan has too many activities on average: $avgActivities per day (recommended: 2-4)"
        ))
      } else {
        IO.unit
      }
    } yield ()
  }

  /**
   * Validate that researched POIs are incorporated into the plan.
   */
  private def validatePOIIncorporation(
    plan: ProposedTravelPlan,
    poiFindings: PointOfInterestFindings
  ): IO[Unit] = {
    IO.defer {
      val researchedPOINames = poiFindings.findings.map(_.pointOfInterest.name).toSet
      val incorporatedPOINames = plan.days
        .flatMap(_.activities)
        .flatMap(_.pointOfInterest)
        .map(_.name)
        .toSet
      
      val missingPOIs = researchedPOINames.filterNot(incorporatedPOINames.contains)
      val incorporationRate = (incorporatedPOINames.intersect(researchedPOINames).size.toDouble / researchedPOINames.size) * 100
      
      if (researchedPOINames.nonEmpty && incorporationRate < 70.0) {
        IO.raiseError(new RuntimeException(
          s"Plan incorporates only ${incorporationRate.round}% of researched POIs (${incorporatedPOINames.intersect(researchedPOINames).size}/${researchedPOINames.size}). Missing: ${missingPOIs.mkString(", ")}"
        ))
      } else {
        IO.unit
      }
    }
  }

  /**
   * Validate basic geographic consistency within days.
   */
  private def validateGeographicConsistency(plan: ProposedTravelPlan): IO[Unit] = {
    plan.days.zipWithIndex.traverse_ { case (day, dayIndex) =>
      if (day.activities.length > 1) {
        val locations = day.activities.map(_.location)
        val uniqueLocations = locations.distinct
        
        // Flag days with many different locations as potentially problematic
        if (uniqueLocations.length > 4) {
          TripperLogger.forWorkflow[IO].flatMap { logger =>
            logger.warn(s"Day ${dayIndex + 1} has activities in ${uniqueLocations.length} different locations: ${uniqueLocations.mkString(", ")}")
          }
        } else {
          IO.unit
        }
      } else {
        IO.unit
      }
    }
  }

  /**
   * Validate the overall structure of the plan.
   */
  def validatePlanStructure(plan: ProposedTravelPlan): IO[Unit] = {
    for {
      // Validate summary
      _ <- if (plan.summary.trim.isEmpty) {
        IO.raiseError(new RuntimeException("Plan summary cannot be empty"))
      } else if (plan.summary.length < 50) {
        IO.raiseError(new RuntimeException("Plan summary is too short (minimum 50 characters)"))
      } else {
        IO.unit
      }
      
      // Validate days structure
      _ <- if (plan.days.isEmpty) {
        IO.raiseError(new RuntimeException("Plan must contain at least one day"))
      } else {
        IO.unit
      }
      
      // Validate each day and its activities
      _ <- plan.days.zipWithIndex.traverse_ { case (day, index) =>
        for {
          // Validate day structure
          _ <- if (day.locationAndCountry.trim.isEmpty) {
            IO.raiseError(new RuntimeException(s"Day ${index + 1} location cannot be empty"))
          } else {
            IO.unit
          }
          
          // Validate activities
          _ <- day.activities.zipWithIndex.traverse_ { case (activity, actIndex) =>
            if (activity.name.trim.isEmpty) {
              IO.raiseError(new RuntimeException(s"Day ${index + 1}, Activity ${actIndex + 1}: name cannot be empty"))
            } else if (activity.description.trim.isEmpty) {
              IO.raiseError(new RuntimeException(s"Day ${index + 1}, Activity ${actIndex + 1}: description cannot be empty"))
            } else if (activity.location.trim.isEmpty) {
              IO.raiseError(new RuntimeException(s"Day ${index + 1}, Activity ${actIndex + 1}: location cannot be empty"))
            } else {
              // Validate time format if present
              activity.time match {
                case Some(time) if !time.matches("""^([01]?[0-9]|2[0-3]):[0-5][0-9]$""") =>
                  IO.raiseError(new RuntimeException(s"Day ${index + 1}, Activity ${actIndex + 1}: invalid time format '$time' (expected HH:MM)"))
                case _ =>
                  IO.unit
              }
            }
          }
        } yield ()
      }
    } yield ()
  }

  /**
   * Generate a range of dates from start to end inclusive.
   */
  private def generateDateRange(startDate: LocalDate, endDate: LocalDate): List[LocalDate] = {
    val days = java.time.temporal.ChronoUnit.DAYS.between(startDate, endDate) + 1
    (0L until days).map(startDate.plusDays).toList
  }
}
