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
   * Enhanced with timing logic, meal breaks, and rest period validation.
   */
  private def validateActivityDistribution(plan: ProposedTravelPlan): IO[Unit] = {
    for {
      // Validate individual day activity counts and timing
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
          // Enhanced timing validation for days with activities
          validateDayTiming(day, index)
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
   * Validate timing logic for a single day including meal breaks and rest periods.
   */
  private def validateDayTiming(day: Day, dayIndex: Int): IO[Unit] = {
    val sortedActivities = day.activities.sortBy(_.time.getOrElse("00:00"))
    
    for {
      _ <- validateMealBreaks(sortedActivities, dayIndex)
      _ <- validateRestPeriods(sortedActivities, dayIndex)
      _ <- validateActivityDuration(sortedActivities, dayIndex)
    } yield ()
  }

  /**
   * Validate that meal breaks are included at appropriate times.
   */
  private def validateMealBreaks(activities: List[Activity], dayIndex: Int): IO[Unit] = {
    val mealActivities = activities.filter(isMealActivity)
    val totalActivities = activities.length
    
    // For days with 4+ activities, expect at least one meal break
    if (totalActivities >= 4 && mealActivities.isEmpty) {
      TripperLogger.forWorkflow[IO].flatMap { logger =>
        logger.warn(s"Day ${dayIndex + 1} has $totalActivities activities but no meal breaks scheduled")
      }
    } else {
      IO.unit
    }
  }

  /**
   * Validate that there are reasonable rest periods between activities.
   */
  private def validateRestPeriods(activities: List[Activity], dayIndex: Int): IO[Unit] = {
    activities.sliding(2).toList.zipWithIndex.traverse_ { case (pair, activityIndex) =>
      (pair(0).time, pair(1).time) match {
        case (Some(startTime), Some(endTime)) =>
          val timeDiff = calculateTimeDifference(startTime, endTime)
          
          // Flag very short gaps between activities
          if (timeDiff < 15) {
            TripperLogger.forWorkflow[IO].flatMap { logger =>
              logger.warn(s"Day ${dayIndex + 1}, Activity ${activityIndex + 1}: Only ${timeDiff} minutes between consecutive activities")
            }
          } else {
            IO.unit
          }
        case _ => IO.unit // Skip if times are missing
      }
    }
  }

  /**
   * Validate that activity durations are reasonable.
   */
  private def validateActivityDuration(activities: List[Activity], dayIndex: Int): IO[Unit] = {
    activities.zipWithIndex.traverse_ { case (activity, activityIndex) =>
      // Check for activities with POI that have reasonable duration expectations
      activity.pointOfInterest match {
        case Some(poi) =>
          poi.estimatedDuration match {
            case Some(duration) if duration.toLowerCase.contains("hour") =>
              val hours = extractHours(duration)
              if (hours > 8) {
                TripperLogger.forWorkflow[IO].flatMap { logger =>
                  logger.warn(s"Day ${dayIndex + 1}, Activity ${activityIndex + 1}: Very long duration estimated: $duration")
                }
              } else {
                IO.unit
              }
            case _ => IO.unit
          }
        case None => IO.unit
      }
    }
  }

  /**
   * Check if an activity is a meal-related activity.
   */
  private def isMealActivity(activity: Activity): Boolean = {
    val mealKeywords = List("restaurant", "cafe", "dinner", "lunch", "breakfast", "food", "meal", "cuisine")
    val searchText = (activity.name + " " + activity.description + " " + activity.location).toLowerCase
    mealKeywords.exists(keyword => searchText.contains(keyword))
  }

  /**
   * Extract number of hours from duration string.
   */
  private def extractHours(duration: String): Double = {
    try {
      val hourPattern = """(\d+(?:\.\d+)?)\s*hour""".r
      hourPattern.findFirstMatchIn(duration) match {
        case Some(matched) => matched.group(1).toDouble
        case None => 2.0 // Default assumption
      }
    } catch {
      case _: Exception => 2.0
    }
  }

  /**
   * Validate that researched POIs are incorporated into the plan with quality.
   * Enhanced to check research integration quality beyond just name matching.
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
      
      // Basic incorporation rate check
      if (researchedPOINames.nonEmpty && incorporationRate < 70.0) {
        IO.raiseError(new RuntimeException(
          s"Plan incorporates only ${incorporationRate.round}% of researched POIs (${incorporatedPOINames.intersect(researchedPOINames).size}/${researchedPOINames.size}). Missing: ${missingPOIs.mkString(", ")}"
        ))
      } else {
        // Enhanced quality validation
        validateResearchIntegrationQuality(plan, poiFindings)
      }
    }
  }

  /**
   * Validate that research findings are actually used in activity descriptions.
   */
  private def validateResearchIntegrationQuality(
    plan: ProposedTravelPlan,
    poiFindings: PointOfInterestFindings
  ): IO[Unit] = {
    val activitiesWithPOI = plan.days
      .flatMap(_.activities)
      .filter(_.pointOfInterest.isDefined)
    
    activitiesWithPOI.zipWithIndex.traverse_ { case (activity, index) =>
      activity.pointOfInterest match {
        case Some(poi) =>
          // Find the corresponding research finding
          poiFindings.findings.find(_.pointOfInterest.name == poi.name) match {
            case Some(finding) =>
              validateResearchUsage(activity, finding, index)
            case None =>
              // POI is in plan but not in research findings
              TripperLogger.forWorkflow[IO].flatMap { logger =>
                logger.warn(s"Activity ${index + 1}: POI '${poi.name}' is in plan but not in research findings")
              }
          }
        case None => IO.unit
      }
    }
  }

  /**
   * Validate that research findings are meaningfully incorporated into activity descriptions.
   */
  private def validateResearchUsage(
    activity: Activity,
    finding: ResearchedPointOfInterest,
    activityIndex: Int
  ): IO[Unit] = {
    val description = activity.description.toLowerCase
    val research = finding.research.toLowerCase
    
    // Check if research content is reflected in activity description
    val researchKeywords = extractResearchKeywords(research)
    val descriptionWords = description.split("\\s+").toSet
    
    val keywordMatches = researchKeywords.intersect(descriptionWords).size
    val researchQualityScore = (keywordMatches.toDouble / researchKeywords.size) * 100
    
    if (researchQualityScore < 30.0) {
      TripperLogger.forWorkflow[IO].flatMap { logger =>
        logger.warn(s"Activity ${activityIndex + 1}: Low research integration quality (${researchQualityScore.round}%) for POI '${finding.pointOfInterest.name}'. Consider incorporating more research findings.")
      }
    } else {
      IO.unit
    }
  }

  /**
   * Extract meaningful keywords from research text.
   */
  private def extractResearchKeywords(research: String): Set[String] = {
    // Remove common words and extract meaningful keywords
    val commonWords = Set("the", "a", "an", "and", "or", "but", "in", "on", "at", "to", "for", "of", "with", "by", "is", "are", "was", "were", "be", "been", "have", "has", "had", "do", "does", "did", "will", "would", "could", "should", "may", "might", "can", "this", "that", "these", "those", "it", "its", "they", "them", "their", "you", "your", "we", "our", "i", "my")
    
    research
      .replaceAll("[^a-zA-Z0-9\\s]", " ") // Remove punctuation
      .split("\\s+")
      .map(_.toLowerCase)
      .filter(word => word.length > 2 && !commonWords.contains(word))
      .toSet
  }

  /**
   * Validate geographic consistency within days using practical heuristics.
   * Checks for city consistency, location proximity indicators, and travel feasibility.
   */
  private def validateGeographicConsistency(plan: ProposedTravelPlan): IO[Unit] = {
    plan.days.zipWithIndex.traverse_ { case (day, dayIndex) =>
      if (day.activities.length > 1) {
        // Enhanced geographic validation
        for {
          _ <- validateCityConsistency(day, dayIndex)
          _ <- validateLocationProximity(day, dayIndex)
          _ <- validateTravelFeasibility(day, dayIndex)
        } yield ()
      } else {
        IO.unit
      }
    }
  }

  /**
   * Validate that activities within a day are in the same city or logical geographic area.
   */
  private def validateCityConsistency(day: Day, dayIndex: Int): IO[Unit] = {
    val cities = day.activities.map(activity => extractCity(activity.location)).distinct
    
    if (cities.length > 2) {
      IO.raiseError(new RuntimeException(
        s"Day ${dayIndex + 1} has activities in too many different cities: ${cities.mkString(", ")} (maximum 2 cities per day)"
      ))
    } else {
      IO.unit
    }
  }

  /**
   * Validate location proximity using heuristic distance indicators.
   */
  private def validateLocationProximity(day: Day, dayIndex: Int): IO[Unit] = {
    val locations = day.activities.map(_.location).distinct
    
    // Flag days with many different locations as potentially problematic
    if (locations.length > 4) {
      TripperLogger.forWorkflow[IO].flatMap { logger =>
        logger.warn(s"Day ${dayIndex + 1} has activities in ${locations.length} different locations: ${locations.mkString(", ")}")
      }
    } else {
      IO.unit
    }
  }

  /**
   * Validate travel feasibility between activities using time-based heuristics.
   */
  private def validateTravelFeasibility(day: Day, dayIndex: Int): IO[Unit] = {
    val sortedActivities = day.activities.sortBy(_.time.getOrElse("00:00"))
    
    sortedActivities.sliding(2).toList.zipWithIndex.traverse_ { case (pair, activityIndex) =>
      (pair(0).time, pair(1).time) match {
        case (Some(startTime), Some(endTime)) =>
          val timeDiff = calculateTimeDifference(startTime, endTime)
          val differentLocations = pair(0).location != pair(1).location
          
          if (differentLocations && timeDiff < 30) {
            TripperLogger.forWorkflow[IO].flatMap { logger =>
              logger.warn(s"Day ${dayIndex + 1}, Activity ${activityIndex + 1}: Only ${timeDiff} minutes between activities at different locations (${pair(0).location} -> ${pair(1).location})")
            }
          } else {
            IO.unit
          }
        case _ => IO.unit // Skip if times are missing
      }
    }
  }

  /**
   * Extract city name from location string using simple heuristics.
   */
  private def extractCity(location: String): String = {
    // Try to extract city before commas or parentheses
    val cleanLocation = location.split(",")(0).split("\\(")(0).trim
    
    // Common location patterns to extract city
    val patterns = List(
      """(.+?),\s*.*""".r, // City, Country
      """(.+?)\s+\w+""".r, // City District
      """(.+?)\s+Area""".r, // City Area
      """(.+?)\s+Center""".r, // City Center
      """(.+?)\s+District""".r // City District
    )
    
    patterns.foldLeft(cleanLocation) { case (result, pattern) =>
      pattern.findFirstMatchIn(result) match {
        case Some(matched) => matched.group(1).trim
        case None => result
      }
    }
  }

  /**
   * Calculate time difference in minutes between two HH:MM times.
   */
  private def calculateTimeDifference(startTime: String, endTime: String): Int = {
    try {
      val startParts = startTime.split(":").map(_.toInt)
      val endParts = endTime.split(":").map(_.toInt)
      
      val startMinutes = startParts(0) * 60 + startParts(1)
      val endMinutes = endParts(0) * 60 + endParts(1)
      
      math.abs(endMinutes - startMinutes)
    } catch {
      case _: Exception => 0 // Return 0 if parsing fails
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
    (0L).until(days).map(startDate.plusDays).toList
  }
}
