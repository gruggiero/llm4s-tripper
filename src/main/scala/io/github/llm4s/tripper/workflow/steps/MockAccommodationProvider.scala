package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import cats.syntax.all._
import io.github.llm4s.tripper.domain.*

import java.time.LocalDate
import scala.util.Random

/**
 * Mock accommodation provider that generates realistic accommodation data.
 * Used for Phase 1 of accommodation discovery before MCP integration.
 */
object MockAccommodationProvider {
  
  /**
   * Search for accommodations in a specific location for given dates.
   * 
   * @param location The city/location to search in
   * @param checkIn Check-in date
   * @param checkOut Check-out date
   * @param travelers Number of travelers (affects room requirements)
   * @return IO containing list of available accommodations
   */
  def searchAccommodations(
    location: String, 
    checkIn: LocalDate, 
    checkOut: LocalDate,
    travelers: Int
  ): IO[List[Stay]] = {
    IO.delay {
      generateMockStays(location, checkIn, checkOut, travelers)
    }
  }
  
  /**
   * Search accommodations for multiple locations in parallel.
   * 
   * @param searchRequests List of accommodation search requests
   * @return IO containing list of all found accommodations
   */
  def searchAccommodationsParallel(
    searchRequests: List[AccommodationSearchRequest]
  ): IO[List[Stay]] = {
    searchRequests.parTraverse { request =>
      searchAccommodations(request.location, request.checkIn, request.checkOut, request.travelers)
    }.map(_.flatten)
  }
  
  /**
   * Generate realistic mock stays for a location and date range.
   */
  private def generateMockStays(
    location: String, 
    checkIn: LocalDate, 
    checkOut: LocalDate,
    travelers: Int
  ): List[Stay] = {
    val random = new Random(42) // Create new Random instance per search for consistency
    val nights = java.time.temporal.ChronoUnit.DAYS.between(checkIn, checkOut).toInt
    
    // Generate 3-6 accommodations per location, always include Hotel as first option
    val accommodationCount = 3 + random.nextInt(4)
    
    val hotelStay = Stay(
      location = location,
      checkIn = checkIn,
      checkOut = checkOut,
      accommodationType = AccommodationType.Hotel,
      name = Some(s"${location} Grand Hotel 1"),
      bookingLink = Some(s"https://mock-booking.com/${location.toLowerCase.replace(" ", "-")}-1"),
      priceRange = Some(generatePriceRange(AccommodationType.Hotel, nights, travelers, random))
    )
    
    val otherStays = (2).to(accommodationCount).map { index =>
      val accommodationType = randomAccommodationType(random)
      val name = generateAccommodationName(location, accommodationType, index)
      val bookingLink = s"https://mock-booking.com/${location.toLowerCase.replace(" ", "-")}-${index}"
      val priceRange = generatePriceRange(accommodationType, nights, travelers, random)
      
      Stay(
        location = location,
        checkIn = checkIn,
        checkOut = checkOut,
        accommodationType = accommodationType,
        name = Some(name),
        bookingLink = Some(bookingLink),
        priceRange = Some(priceRange)
      )
    }.toList
    
    hotelStay :: otherStays
  }
  
  /**
   * Generate a realistic accommodation name based on location and type.
   */
  private def generateAccommodationName(location: String, accommodationType: AccommodationType, index: Int): String = {
    accommodationType match {
      case AccommodationType.Hotel =>
        s"${location} Grand Hotel $index"
      case AccommodationType.Hostel =>
        s"${location} Backpacker Hostel $index"
      case AccommodationType.Airbnb =>
        s"Cozy ${location} Apartment $index"
      case AccommodationType.Apartment =>
        s"${location} City Center Apartment $index"
      case AccommodationType.Guesthouse =>
        s"${location} Friendly Guesthouse $index"
      case AccommodationType.Other =>
        s"${location} Unique Stay $index"
    }
  }
  
  /**
   * Generate realistic price ranges based on accommodation type, duration, and travelers.
   */
  private def generatePriceRange(accommodationType: AccommodationType, nights: Int, travelers: Int, random: Random): String = {
    val basePricePerNight = accommodationType match {
      case AccommodationType.Hotel => 80 + random.nextInt(120) // $80-200/night
      case AccommodationType.Hostel => 20 + random.nextInt(30)  // $20-50/night
      case AccommodationType.Airbnb => 60 + random.nextInt(90)  // $60-150/night
      case AccommodationType.Apartment => 70 + random.nextInt(100) // $70-170/night
      case AccommodationType.Guesthouse => 40 + random.nextInt(60)  // $40-100/night
      case AccommodationType.Other => 50 + random.nextInt(80)       // $50-130/night
    }
    
    val totalPrice = basePricePerNight * nights * (1 + travelers * 0.3) // Add 30% per additional traveler
    val formattedPrice = f"$$${totalPrice.toInt}"
    
    s"${formattedPrice} total"
  }
  
  /**
   * Randomly select an accommodation type with realistic distribution.
   */
  private def randomAccommodationType(random: Random): AccommodationType = {
    val types = Array(
      AccommodationType.Hotel,      // Most common
      AccommodationType.Airbnb,    // Popular
      AccommodationType.Apartment, // Common
      AccommodationType.Hostel,    // Budget option
      AccommodationType.Guesthouse, // Mid-range
      AccommodationType.Other      // Unique stays
    )
    val weights = Array(30, 25, 20, 10, 10, 5) // Percentage weights
    selectWeightedRandom(types, weights, random)
  }
  
  /**
   * Select a random item from array using weighted probabilities.
   */
  private def selectWeightedRandom[T](items: Array[T], weights: Array[Int], random: Random): T = {
    val totalWeight = weights.sum
    var randomWeight = random.nextInt(totalWeight)
    
    weights.indices.zip(weights).find { case (_, weight) =>
      randomWeight -= weight
      randomWeight < 0
    }.map { case (i, _) => items(i) }.getOrElse(items.head)
  }
}

/**
 * Request for accommodation search.
 */
case class AccommodationSearchRequest(
  location: String,
  checkIn: LocalDate,
  checkOut: LocalDate,
  travelers: Int
)
