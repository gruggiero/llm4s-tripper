package io.github.llm4s.tripper.domain

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

class TravelerSpec extends AnyFlatSpec with Matchers {
  
  "Travelers.empty" should "create an empty travelers collection" in {
    val travelers: Travelers = Travelers.empty
    assert(travelers.isEmpty)
    assert(travelers.size == 0)
  }
  
  "Travelers.toPromptContribution" should "return default message for empty travelers" in {
    val travelers: Travelers = Travelers.empty
    val contribution: String = travelers.toPromptContribution
    contribution shouldBe "No information could be found about travelers"
  }
  
  it should "format single traveler correctly" in {
    val traveler: Traveler = Traveler(
      name = "Alice",
      interests = List("art", "history"),
      dietaryRestrictions = List.empty,
      mobilityConsiderations = None
    )
    val travelers: Travelers = Travelers(List(traveler))
    val contribution: String = travelers.toPromptContribution
    
    assert(contribution.contains("1 traveler(s)"))
    assert(contribution.contains("Alice"))
    assert(contribution.contains("art, history"))
  }
  
  it should "include dietary restrictions when present" in {
    val traveler: Traveler = Traveler(
      name = "Bob",
      interests = List("food"),
      dietaryRestrictions = List("vegetarian", "gluten-free"),
      mobilityConsiderations = None
    )
    val travelers: Travelers = Travelers(List(traveler))
    val contribution: String = travelers.toPromptContribution
    
    assert(contribution.contains("dietary: vegetarian, gluten-free"))
  }
  
  it should "format multiple travelers correctly" in {
    val traveler1: Traveler = Traveler(
      name = "Alice",
      interests = List("art"),
      dietaryRestrictions = List.empty,
      mobilityConsiderations = None
    )
    val traveler2: Traveler = Traveler(
      name = "Bob",
      interests = List("food"),
      dietaryRestrictions = List("vegan"),
      mobilityConsiderations = None
    )
    val travelers: Travelers = Travelers(List(traveler1, traveler2))
    val contribution: String = travelers.toPromptContribution
    
    assert(contribution.contains("2 traveler(s)"))
    assert(contribution.contains("Alice"))
    assert(contribution.contains("Bob"))
  }
}
