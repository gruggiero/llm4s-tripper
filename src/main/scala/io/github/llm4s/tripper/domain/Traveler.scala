package io.github.llm4s.tripper.domain

/**
 * Represents an individual traveler with their preferences and interests.
 */
final case class Traveler(
  name: String,
  interests: List[String],
  dietaryRestrictions: List[String],
  mobilityConsiderations: Option[String]
)

/**
 * Collection of travelers for a trip.
 */
final case class Travelers(travelers: List[Traveler]) {
  def isEmpty: Boolean = travelers.isEmpty
  def size: Int = travelers.size
  
  /**
   * Generates a prompt contribution describing the travelers.
   * Used to inject traveler context into LLM prompts.
   */
  def toPromptContribution: String = {
    if (isEmpty) {
      "No information could be found about travelers"
    } else {
      val travelerDescriptions: List[String] = travelers.map { traveler =>
        val interestsStr: String = 
          if (traveler.interests.isEmpty) {
            "no specific interests"
          } else {
            traveler.interests.mkString(", ")
          }
        
        val dietaryStr: String = 
          if (traveler.dietaryRestrictions.isEmpty) {
            ""
          } else {
            s" (dietary: ${traveler.dietaryRestrictions.mkString(", ")})"
          }
        
        s"${traveler.name}: interested in $interestsStr$dietaryStr"
      }
      
      s"${travelers.size} traveler(s):\n${travelerDescriptions.mkString("\n")}"
    }
  }
}

object Travelers {
  val empty: Travelers = Travelers(List.empty)
}
