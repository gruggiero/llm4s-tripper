package io.github.llm4s.tripper.workflow.steps

import io.github.llm4s.tripper.domain.*

/**
 * Prompt builder for POI discovery using the planner LLM.
 * Constructs detailed prompts with travel context and structured output requirements.
 */
object POIDiscoveryPrompt {

  /**
   * Build a comprehensive prompt for POI discovery.
   * 
   * @param travelBrief The user's travel brief with destination and preferences
   * @param travelers List of travelers with their preferences
   * @return Formatted prompt string for the planner LLM
   */
  def buildPrompt(travelBrief: TravelBrief, travelers: List[Traveler]): String = {
    s"""You are an expert travel planner specializing in discovering points of interest for personalized travel experiences.

Based on the following travel information, please suggest 8-12 relevant points of interest that would be perfect for this trip.

## Travel Details
**Destination:** ${travelBrief.to}
**Origin:** ${travelBrief.from}
**Dates:** ${travelBrief.startDate} to ${travelBrief.endDate}
${getTransportPreference(travelBrief)}
${getAdditionalNotes(travelBrief)}

## Traveler Profiles
${buildTravelerProfiles(travelers)}

## Instructions
Please suggest a diverse mix of points of interest that:
1. Match the travelers' interests and preferences
2. Are suitable for the destination and travel dates
3. Offer a good variety of experiences (cultural, entertainment, dining, etc.)
4. Are realistic to visit within the trip duration
5. Include both popular attractions and some hidden gems

## Response Format
Please respond with a JSON array of points of interest. Each POI should include:
- name: The official name of the place
- location: Specific location or area within the destination
- description: Brief description of what makes it special
- category: One of: Museum, Restaurant, Park, Monument, Beach, Shopping, Entertainment, Cultural, Historical, Nature, Other
- estimatedDuration: Suggested time to spend there (optional)

Example format:
```json
[
  {
    "name": "Louvre Museum",
    "location": "1st arrondissement, Paris",
    "description": "World's largest art museum and historic monument",
    "category": "Museum",
    "estimatedDuration": "3-4 hours"
  }
]
```

Please provide your recommendations now:"""
  }

  /**
   * Get transport preference from travel brief.
   */
  private def getTransportPreference(travelBrief: TravelBrief): String = {
    travelBrief match {
      case journey: JourneyTravelBrief =>
        journey.transportPreference.map(t => s"**Transport Preference:** $t").getOrElse("")
      case null => ""
    }
  }

  /**
   * Get additional notes from travel brief.
   */
  private def getAdditionalNotes(travelBrief: TravelBrief): String = {
    travelBrief match {
      case journey: JourneyTravelBrief =>
        journey.additionalNotes.map(n => s"**Additional Notes:** $n").getOrElse("")
      case null => ""
    }
  }

  /**
   * Build traveler profiles section of the prompt.
   */
  private def buildTravelerProfiles(travelers: List[Traveler]): String = {
    if (travelers.isEmpty) {
      "No specific traveler information provided"
    } else {
      travelers.zipWithIndex.map { case (traveler, index) =>
        s"""**Traveler ${index + 1}:**
${buildTravelerDetails(traveler)}"""
      }.mkString("\n\n")
    }
  }

  /**
   * Build details for a single traveler.
   */
  private def buildTravelerDetails(traveler: Traveler): String = {
    val details = List(
      Some(s"Name: ${traveler.name}"),
      if (traveler.interests.nonEmpty) Some(s"Interests: ${traveler.interests.mkString(", ")}") else None,
      if (traveler.dietaryRestrictions.nonEmpty) Some(s"Dietary Restrictions: ${traveler.dietaryRestrictions.mkString(", ")}") else None,
      traveler.mobilityConsiderations.map(m => s"Mobility Considerations: $m")
    ).flatten
    
    if (details.nonEmpty) {
      details.mkString("\n")
    } else {
      "No specific preferences or restrictions provided"
    }
  }
}
