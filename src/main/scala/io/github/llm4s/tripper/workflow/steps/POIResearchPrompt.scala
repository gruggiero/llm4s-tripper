package io.github.llm4s.tripper.workflow.steps

import io.github.llm4s.tripper.domain.*

/**
 * Utility object for building comprehensive research prompts for POI research.
 * Creates detailed prompts that guide the researcher LLM to gather relevant information
 * about specific points of interest.
 */
object POIResearchPrompt {

  /**
   * Build a comprehensive research prompt for a specific point of interest.
   * 
   * @param poi The point of interest to research
   * @param travelers List of travelers for context
   * @return Detailed prompt string for the researcher LLM
   */
  def buildPrompt(poi: PointOfInterest, travelers: List[Traveler]): String = {
    s"""You are a travel research expert specializing in gathering comprehensive information about points of interest. Your task is to research the following POI and provide detailed, practical information for travelers.

POI TO RESEARCH:
- Name: ${poi.name}
- Location: ${poi.location}
- Category: ${poi.category}
- Current Description: ${poi.description}
${poi.estimatedDuration.map(d => s"- Estimated Duration: $d").getOrElse("")}

TRAVELER CONTEXT:
${buildTravelerContext(travelers)}

RESEARCH REQUIREMENTS:
Please provide comprehensive research covering these areas:

1. **Detailed Information**: Expand on the basic description with interesting facts, historical context, and what makes this place special.

2. **Practical Information**: 
   - Best times to visit
   - Ticket prices and booking requirements
   - Opening hours and seasonal variations
   - Accessibility considerations
   - Transportation options and parking

3. **Traveler-Specific Insights**:
   - How this POI aligns with traveler interests
   - Tips for different types of travelers
   - Potential challenges or considerations

4. **Nearby Attractions**: What else is nearby that might interest the travelers

5. **Current Status**: Any recent news, renovations, or temporary closures

OUTPUT FORMAT:
Please respond in the following JSON format:
{
  "research": "Detailed research text covering all requirements above",
  "links": [
    {
      "url": "https://example.com/official-site",
      "title": "Official Website",
      "description": "Brief description of what this link contains"
    }
  ],
  "imageLinks": [
    {
      "url": "https://example.com/image.jpg",
      "title": "Photo Title",
      "description": "Brief description of the image"
    }
  ]
}

IMPORTANT GUIDELINES:
- Provide 3-5 high-quality, relevant links including official websites
- Include 2-4 image links showing different aspects of the POI
- Ensure all URLs are valid and accessible
- Focus on practical, actionable information for travelers
- Keep the research comprehensive but concise (around 300-500 words)
- Include current information that would be valuable for trip planning

Please begin your research now:"""
  }

  /**
   * Build a comprehensive research prompt for a specific point of interest with MCP tools enabled.
   * Guides the LLM to use available tools for real-time research.
   * 
   * @param poi The point of interest to research
   * @param travelers List of travelers for context
   * @return Detailed prompt string for the researcher LLM with tool calling guidance
   */
  def buildMCPEnabledPrompt(poi: PointOfInterest, travelers: List[Traveler]): String = {
    s"""You are a travel research expert with access to powerful research tools. Your task is to research the following POI using both your knowledge and the available tools to provide the most comprehensive, up-to-date information for travelers.

POI TO RESEARCH:
- Name: ${poi.name}
- Location: ${poi.location}
- Category: ${poi.category}
- Current Description: ${poi.description}
${poi.estimatedDuration.map(d => s"- Estimated Duration: $d").getOrElse("")}

TRAVELER CONTEXT:
${buildTravelerContext(travelers)}

AVAILABLE RESEARCH TOOLS:
- **brave_web_search**: Search the web for current information about the POI
- **wikipedia**: Get comprehensive encyclopedia information about the POI
- **fetch**: Access specific websites for detailed information
- **google_maps**: Get location data, reviews, and nearby attractions

RESEARCH STRATEGY:
Use your tools to gather real-time, accurate information:

1. **Start with web search** for current status, recent news, and practical information
2. **Use Wikipedia** for historical context and comprehensive background
3. **Google Maps** for location details, reviews, and nearby attractions
4. **Fetch official websites** for the most accurate opening hours, prices, and booking information

RESEARCH REQUIREMENTS:
Provide comprehensive research covering these areas:

1. **Current Information**: Latest status, recent news, temporary closures, COVID restrictions
2. **Practical Details**: Opening hours, ticket prices, booking requirements, accessibility
3. **Historical Context**: Background, significance, interesting facts
4. **Traveler Insights**: How it matches traveler interests, tips, considerations
5. **Location & Nearby**: Transportation, parking, nearby attractions, restaurants
6. **Reviews & Reputation**: Current visitor experiences, ratings, common feedback

OUTPUT FORMAT:
After using your tools, respond in the following JSON format:
{
  "research": "Comprehensive research text incorporating tool results and your analysis",
  "links": [
    {
      "url": "https://example.com/official-site",
      "title": "Official Website",
      "description": "Brief description of what this link contains"
    }
  ],
  "imageLinks": [
    {
      "url": "https://example.com/image.jpg",
      "title": "Photo Title",
      "description": "Brief description of the image"
    }
  ]
}

TOOL USAGE GUIDELINES:
- Always use tools for current information (prices, hours, status)
- Cross-reference information from multiple sources
- Include specific data from tool results in your research
- Focus on practical, actionable information for travelers
- Keep research comprehensive but concise (300-500 words)
- Cite specific findings from your tool research

Please begin your research by using the appropriate tools:"""
  }

  /**
   * Build traveler context information for the research prompt.
   * 
   * @param travelers List of travelers
   * @return Formatted string with traveler information
   */
  private def buildTravelerContext(travelers: List[Traveler]): String = {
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
   * Get the researcher system message that sets up the LLM persona.
   * 
   * @return System message for the researcher LLM
   */
  def getResearcherSystemMessage: String = {
    """You are an expert travel researcher with deep knowledge of destinations, attractions, and practical travel information. Your research is thorough, accurate, and focused on providing actionable insights for travelers. You excel at finding the most relevant and up-to-date information about points of interest, including practical details that help travelers plan their visits effectively."""
  }

  /**
   * Get the MCP-enabled researcher system message that sets up the LLM persona with tool calling capabilities.
   * 
   * @return System message for the MCP-enabled researcher LLM
   */
  def getMCPEnabledResearcherSystemMessage: String = {
    """You are an expert travel researcher with access to powerful real-time research tools. You combine your deep knowledge of destinations with current data from web search, Wikipedia, Google Maps, and direct website access to provide the most comprehensive and up-to-date travel information possible.

Your research approach:
1. Use tools to gather current, factual information (prices, hours, status)
2. Cross-reference multiple sources for accuracy
3. Combine tool results with your expertise for insightful analysis
4. Focus on practical, actionable information that helps travelers plan better

You excel at leveraging web search for latest news, Wikipedia for historical context, Google Maps for location insights, and direct website access for official information. Your research is always current, accurate, and highly valuable for trip planning."""
  }
}
