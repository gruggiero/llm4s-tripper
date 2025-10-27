package io.github.llm4s.tripper.domain

import java.time.LocalDate

/**
 * Supported transport modes for travel.
 */
enum TransportMode:
  case Flight
  case Train
  case Car
  case Bus
  case Ferry
  case Mixed

/**
 * Represents a travel brief submitted by the user.
 * This is the starting input for the travel planning workflow.
 */
sealed trait TravelBrief:
  def from: String
  def to: String
  def startDate: LocalDate
  def endDate: LocalDate

/**
 * A journey-based travel brief with explicit origin and destination.
 */
final case class JourneyTravelBrief(
  from: String,
  to: String,
  startDate: LocalDate,
  endDate: LocalDate,
  transportPreference: Option[TransportMode],
  additionalNotes: Option[String]
) extends TravelBrief
