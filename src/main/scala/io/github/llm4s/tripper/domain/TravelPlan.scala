package io.github.llm4s.tripper.domain

import java.time.LocalDate

/**
 * Types of accommodation.
 */
enum AccommodationType:
  case Hotel
  case Hostel
  case Airbnb
  case Apartment
  case Guesthouse
  case Other

/**
 * A complete travel plan with daily itinerary and accommodations.
 * This is the final output of the travel planning workflow.
 */
final case class TravelPlan(
  days: List[Day],
  accommodations: List[Stay],
  summary: String,
  htmlContent: Option[String]
)

/**
 * A proposed travel plan before accommodation search.
 */
final case class ProposedTravelPlan(
  days: List[Day],
  summary: String,
  htmlContent: String
)

/**
 * A single day in the travel itinerary.
 */
final case class Day(
  date: LocalDate,
  locationAndCountry: String,
  activities: List[Activity],
  notes: Option[String]
)

/**
 * An activity within a day.
 */
final case class Activity(
  time: Option[String],
  name: String,
  description: String,
  location: String,
  pointOfInterest: Option[PointOfInterest]
)

/**
 * Accommodation information for a stay.
 */
final case class Stay(
  location: String,
  checkIn: LocalDate,
  checkOut: LocalDate,
  accommodationType: AccommodationType,
  name: Option[String],
  bookingLink: Option[String],
  priceRange: Option[String]
)
