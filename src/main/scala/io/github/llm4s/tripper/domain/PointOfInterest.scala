package io.github.llm4s.tripper.domain

/**
 * Categories for points of interest.
 */
enum POICategory:
  case Museum
  case Restaurant
  case Park
  case Monument
  case Beach
  case Shopping
  case Entertainment
  case Cultural
  case Historical
  case Nature
  case Other

/**
 * Represents a point of interest (POI) to visit during the trip.
 */
final case class PointOfInterest(
  name: String,
  location: String,
  description: String,
  category: POICategory,
  estimatedDuration: Option[String]
)

/**
 * Research findings for a specific point of interest.
 */
final case class ResearchedPointOfInterest(
  pointOfInterest: PointOfInterest,
  research: String,
  links: List[InternetResource],
  imageLinks: List[InternetResource]
)

/**
 * An internet resource (link) with metadata.
 */
final case class InternetResource(
  url: String,
  title: Option[String],
  description: Option[String]
)

/**
 * Collection of POI ideas generated during planning.
 */
final case class ItineraryIdeas(
  pointsOfInterest: List[PointOfInterest],
  overallTheme: Option[String]
)

/**
 * Collection of research findings for multiple POIs.
 */
final case class PointOfInterestFindings(
  findings: List[ResearchedPointOfInterest]
)
