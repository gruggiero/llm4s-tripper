package io.github.llm4s.tripper.workflow.steps

import io.github.llm4s.tripper.domain.*

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Utility object for building comprehensive travel plan generation prompts.
 * Creates detailed prompts that guide the planner LLM to generate structured
 * travel plans incorporating researched POI information.
 */
object PlanGenerationPrompt {

  /**
   * Build a comprehensive prompt for travel plan generation.
   * 
   * @param travelBrief The user's travel brief with dates and preferences
   * @param travelers List of travelers with their interests and needs
   * @param poiFindings Detailed research findings for all POIs
   * @return Detailed prompt string for the planner LLM
   */
  def buildPrompt(
    travelBrief: TravelBrief,
    travelers: List[Traveler],
    poiFindings: PointOfInterestFindings
  ): String = {
    s"""You are an expert travel planner specializing in creating detailed, practical itineraries. Your task is to create a comprehensive travel plan that incorporates the researched points of interest and traveler preferences.

TRAVEL BRIEF:
${buildTravelBriefSection(travelBrief)}

TRAVELERS:
${buildTravelersSection(travelers)}

RESEARCHED POINTS OF INTEREST:
${buildPOIFindingsSection(poiFindings)}

PLANNING REQUIREMENTS:
Please create a detailed day-by-day itinerary that:

1. **Complete Date Coverage**: Include activities for every date from ${formatDate(travelBrief.startDate)} to ${formatDate(travelBrief.endDate)}

2. **POI Integration**: Incorporate the researched POIs into appropriate days and activities. Use the research findings to provide rich, accurate descriptions.

3. **Logical Flow**: Organize activities geographically within each day to minimize travel time and create a natural progression.

4. **Traveler Alignment**: Ensure activities match traveler interests, dietary needs, and mobility considerations.

5. **Practical Timing**: Assign realistic times to activities considering:
   - Travel time between locations
   - Meal times and restaurant visits
   - POI estimated durations
   - Rest periods

6. **Activity Distribution**: Aim for 2-4 major activities per day, with a balance of:
   - Cultural/historical sites
   - Food experiences
   - Leisure time
   - Transportation/logistics

OUTPUT FORMAT:
Please respond in the following JSON format:
{
  "summary": "Brief overview of the travel plan highlighting key experiences and flow",
  "days": [
    {
      "date": "YYYY-MM-DD",
      "locationAndCountry": "City, Country",
      "activities": [
        {
          "time": "HH:MM",
          "name": "Activity Name",
          "description": "Detailed description incorporating research findings",
          "location": "Specific location or venue",
          "pointOfInterest": {
            "name": "POI Name",
            "location": "POI Location", 
            "description": "POI Description",
            "category": "POI Category",
            "estimatedDuration": "Duration"
          }
        }
      ],
      "notes": "Optional notes for the day (transportation, weather, etc.)"
    }
  ]
}

IMPORTANT GUIDELINES:
- Use the research findings to provide accurate, up-to-date information about each POI
- Include specific details from the research (opening hours, ticket prices, accessibility)
- Ensure geographic logic - don't jump between distant locations in the same day
- Consider meal times and include restaurant activities that match dietary restrictions
- Account for mobility considerations in activity selection and pacing
- Provide practical timing that allows for transportation and rest
- Include the POI object for activities that directly correspond to researched points of interest
- Keep descriptions engaging but practical for actual trip planning

Please generate the complete travel plan now:"""
  }

  /**
   * Build the travel brief section of the prompt.
   */
  private def buildTravelBriefSection(travelBrief: TravelBrief): String = {
    val transportInfo = travelBrief match {
      case jtb: JourneyTravelBrief =>
        jtb.transportPreference.map(mode => s"Transport Preference: $mode").getOrElse("No transport preference specified")
      case null => "No transport preference specified"
    }
    
    val notesInfo = travelBrief match {
      case jtb: JourneyTravelBrief =>
        jtb.additionalNotes.map(notes => s"Additional Notes: $notes").getOrElse("No additional notes")
      case null => "No additional notes"
    }

    s"""From: ${travelBrief.from}
To: ${travelBrief.to}
Start Date: ${formatDate(travelBrief.startDate)}
End Date: ${formatDate(travelBrief.endDate)}
Duration: ${calculateDuration(travelBrief.startDate, travelBrief.endDate)} days
$transportInfo
$notesInfo"""
  }

  /**
   * Build the travelers section of the prompt.
   */
  private def buildTravelersSection(travelers: List[Traveler]): String = {
    if (travelers.isEmpty) {
      "No specific traveler information provided."
    } else {
      travelers.zipWithIndex.map { case (traveler, index) =>
        val interests = if (traveler.interests.nonEmpty) 
          traveler.interests.mkString(", ")
        else 
          "general interests"
        
        val restrictions = if (traveler.dietaryRestrictions.nonEmpty)
          s"Dietary restrictions: ${traveler.dietaryRestrictions.mkString(", ")}"
        else 
          "No dietary restrictions"
        
        val mobility = traveler.mobilityConsiderations
          .map(m => s"Mobility considerations: $m")
          .getOrElse("No mobility considerations")

        s"""Traveler ${index + 1}: ${traveler.name}
   - Interests: $interests
   - $restrictions
   - $mobility"""
      }.mkString("\n")
    }
  }

  /**
   * Build the POI findings section of the prompt.
   */
  private def buildPOIFindingsSection(poiFindings: PointOfInterestFindings): String = {
    if (poiFindings.findings.isEmpty) {
      "No POI research findings available."
    } else {
      poiFindings.findings.zipWithIndex.map { case (finding, index) =>
        val poi = finding.pointOfInterest
        s"""${index + 1}. ${poi.name}
   Location: ${poi.location}
   Category: ${poi.category}
   Duration: ${poi.estimatedDuration.getOrElse("Not specified")}
   Research: ${finding.research}
   Links: ${finding.links.map(l => l.title.getOrElse(l.url)).mkString(", ")}"""
      }.mkString("\n\n")
    }
  }

  /**
   * Format a date for display in prompts.
   */
  private def formatDate(date: LocalDate): String = {
    date.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
  }

  /**
   * Calculate the duration between two dates.
   */
  private def calculateDuration(startDate: LocalDate, endDate: LocalDate): Long = {
    java.time.temporal.ChronoUnit.DAYS.between(startDate, endDate) + 1
  }

  /**
   * Get the planner system message for travel plan generation.
   * 
   * @return System message for the planner LLM
   */
  def getPlannerSystemMessage: String = {
    """You are an expert travel planner with deep knowledge of itinerary creation, geographic routing, and practical travel logistics. You excel at creating detailed, realistic travel plans that balance must-see attractions with practical considerations like timing, transportation, and traveler preferences. Your plans are comprehensive yet executable, with accurate information about venues, timing, and logistics."""
  }
}
