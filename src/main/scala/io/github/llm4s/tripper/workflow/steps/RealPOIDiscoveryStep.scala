package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.mcp.{MCPClientManagerLike, MCPClientLike}
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import io.github.llm4s.tripper.workflow.WorkflowError
import org.llm4s.toolapi.ToolFunction
import ujson._
import org.typelevel.log4cats.Logger

/**
 * Real POI discovery step that uses MCP tools to fetch real points of interest
 * for a given destination and traveler interests.
 *
 * Based on Task 1.1 in REAL_TRIP_PLANNING_IMPLEMENTATION.md with exact
 * documented implementation patterns, adapted to existing domain model.
 */
object RealPOIDiscoveryStep {

  /** Request model for POI search via MCP. */
  final case class POISearchRequest(
    destination: String,
    categories: List[String],  // e.g., "restaurant", "museum", "park"
    radius: Int = 5000,  // meters
    maxResults: Int = 20
  )

  /**
   * Create a real POI discovery workflow step.
   *
   * @param clientManager MCP client manager for accessing Google Maps client
   * @param logger Logger for this step
   * @return Workflow function that discovers POIs using real MCP tools
   */
  def apply(
    clientManager: MCPClientManagerLike,
    logger: Logger[IO]
  ): TravelPlanningState => IO[Either[WorkflowError, TravelPlanningState]] = {
    (state: TravelPlanningState) =>
      for {
        _ <- logger.info(s"Starting real POI discovery for ${state.travelBrief.map(_.to).getOrElse("unknown")}")
        
        // Extract destination and traveler interests
        destination <- IO.fromOption(
          state.travelBrief.map(_.to)
        )(WorkflowError.POIDiscoveryWorkflowError("Missing travel destination", new RuntimeException("Missing travel destination")))
        
        interests = state.travelers.flatMap(_.interests)
        
        // Build search request
        searchRequest = buildSearchRequest(destination, interests)
        
        // Get Google Maps MCP client
        googleMapsClient = clientManager.getClient("google-maps")
        
        // Call MCP tool for POI search using native client
        pois <- googleMapsClient match {
          case Some(client) => searchPOIsWithNativeClient(client, searchRequest)
          case None => 
            logger.warn("Google Maps MCP client not available, using fallback") *>
            IO.pure(List.empty[PointOfInterest])
        }
        
        // Filter and rank POIs based on traveler preferences
        rankedPOIs = rankPOIs(pois, state.travelers)
        
        // Create itinerary ideas
        itineraryIdeas = ItineraryIdeas(
          pointsOfInterest = rankedPOIs.take(15),
          overallTheme = Some(s"Curated ${rankedPOIs.take(15).length} POIs for $destination")
        )
        
        _ <- logger.info(s"Discovered ${rankedPOIs.length} POIs")
        
      } yield Right(state.copy(itineraryIdeas = Some(itineraryIdeas)))
  }
  
  private def searchPOIsWithNativeClient(
    client: MCPClientLike,
    request: POISearchRequest
  ): IO[List[PointOfInterest]] = {
    IO.blocking {
      // Find the places_nearby tool from the client
      val tools = client.getTools()
      val placesTool = tools.find(_.name == "maps_search_places")
        .orElse(tools.find(_.name == "places_nearby"))
        .orElse(tools.find(_.name.contains("search")))
      
      placesTool match {
        case Some(tool) =>
          // Execute the tool with search parameters
          val category = request.categories.headOption.getOrElse("tourist_attraction")
          val query = s"$category ${request.destination}"
          val args = ujson.Obj(
            "query" -> query
          )
          
          // Use llm4s tool execution and handle Either result
          val rawResult = tool.asInstanceOf[ToolFunction[ujson.Value, ujson.Value]]
            .execute(args)
            .fold(_ => ujson.Obj(), identity)
            
          // Extract JSON content from MCP response format
          val extractedResult = try {
            val content = rawResult("content").arr
            if (content.nonEmpty && content(0).obj.get("type").map(_.str).contains("text")) {
              val textContent = content(0)("text").str
              ujson.read(textContent)
            } else {
              rawResult
            }
          } catch {
            case _: Exception => rawResult
          }
          extractedResult
            
        case None =>
          println(s"No suitable POI search tool found. Available tools: ${tools.map(_.name).mkString(", ")}")
          ujson.Obj()
      }
    }.map(parsePOIsFromResult)
  }
  
  private def parsePOIsFromResult(result: ujson.Value): List[PointOfInterest] = {
    try {
      val places = result("places").arr.toList
      places.flatMap { place =>
        for {
          name <- place.obj.get("displayName").flatMap(_.obj.get("text")).map(_.str)
          address <- place.obj.get("formattedAddress").map(_.str)
        } yield PointOfInterest(
          name = name,
          category = parseCategory(place.obj.get("types").flatMap(_.arr.headOption).map(_.str).getOrElse("attraction")),
          description = place.obj.get("description").map(_.str).getOrElse(""),
          location = address,
          estimatedDuration = Some(estimateDuration(place.obj.get("types").flatMap(_.arr.headOption).map(_.str).getOrElse("attraction")))
        )
      }
    } catch {
      case e: Exception =>
        println(s"Failed to parse POI results: ${e.getMessage}")
        List.empty
    }
  }
  
  private def parseCategory(categoryStr: String): POICategory = {
    val lower = categoryStr.toLowerCase
    if (lower.contains("museum")) {
      POICategory.Museum
    } else if (lower.contains("restaurant") || lower.contains("food") || lower.contains("cafe")) {
      POICategory.Restaurant
    } else if (lower.contains("park") || lower.contains("garden")) {
      POICategory.Park
    } else if (lower.contains("monument") || lower.contains("statue")) {
      POICategory.Monument
    } else if (lower.contains("beach")) {
      POICategory.Beach
    } else if (lower.contains("shopping") || lower.contains("mall") || lower.contains("store")) {
      POICategory.Shopping
    } else if (lower.contains("entertainment") || lower.contains("theater") || lower.contains("stadium")) {
      POICategory.Entertainment
    } else if (lower.contains("cultural")) {
      POICategory.Cultural
    } else if (lower.contains("historical") || lower.contains("historic")) {
      POICategory.Historical
    } else if (lower.contains("nature") || lower.contains("outdoor")) {
      POICategory.Nature
    } else {
      POICategory.Other
    }
  }
  
  private def estimateDuration(categoryStr: String): String = {
    val lower = categoryStr.toLowerCase
    if (lower.contains("museum")) {
      "2-3 hours"
    } else if (lower.contains("restaurant") || lower.contains("food") || lower.contains("cafe")) {
      "1.5-2 hours"
    } else if (lower.contains("park") || lower.contains("garden") || lower.contains("nature")) {
      "1-2 hours"
    } else if (lower.contains("shopping") || lower.contains("mall") || lower.contains("store")) {
      "2-3 hours"
    } else if (lower.contains("beach")) {
      "3-4 hours"
    } else {
      "1-2 hours"
    }
  }
  
  private def buildSearchRequest(
    destination: String,
    interests: List[String]
  ): POISearchRequest = {
    val categoriesFromInterests = interests.flatMap(interestToCategory)
    val finalCategories = 
      if (categoriesFromInterests.isEmpty) defaultCategories
      else categoriesFromInterests.distinct

    POISearchRequest(
      destination = destination,
      categories = finalCategories,
      radius = 5000,
      maxResults = 20
    )
  }
  
  private def interestToCategory(interest: String): List[String] = {
    val lower = interest.toLowerCase
    if (lower.contains("food") || lower.contains("cuisine") || lower.contains("restaurant")) {
      List("restaurant", "cafe")
    } else if (lower.contains("art") || lower.contains("museum")) {
      List("museum", "art_gallery")
    } else if (lower.contains("history")) {
      List("museum", "historical_site")
    } else if (lower.contains("nature") || lower.contains("park")) {
      List("park", "natural_feature")
    } else if (lower.contains("shopping")) {
      List("shopping_mall", "store")
    } else if (lower.contains("nightlife")) {
      List("bar", "night_club")
    } else {
      List("tourist_attraction")
    }
  }
  
  private val defaultCategories = List("tourist_attraction", "museum", "restaurant", "park")
  
  private def rankPOIs(
    pois: List[PointOfInterest],
    travelers: List[Traveler]
  ): List[PointOfInterest] = {
    val interests = travelers.flatMap(_.interests.map(_.toLowerCase))

    if (interests.isEmpty) {
      pois
    } else {
      pois.sortBy { poi =>
        val searchText = (poi.name + " " + poi.description + " " + poi.category.toString).toLowerCase
        val matchScore = interests.count(interest => searchText.contains(interest))
        -matchScore
      }
    }
  }
}
