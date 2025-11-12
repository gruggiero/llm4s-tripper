package io.github.llm4s.tripper.mcp

import cats.effect.{IO, Resource}
import cats.implicits._
import org.http4s._
import org.http4s.dsl.io._
import org.http4s.circe._
import org.http4s.implicits._
import org.http4s.ember.server.EmberServerBuilder
import com.comcast.ip4s.{ipv4, Port}
import io.circe._
import io.circe.syntax._
import scala.util.Random

/**
 * Mock MCP Server for testing accommodation search tools.
 * Simulates the MCP protocol with predefined accommodation search responses.
 */
object MockMCPServer {
  
  /**
   * Start the mock MCP server on the specified port.
   */
  def startServer(port: Int): Resource[IO, Unit] = {
    val routes = HttpRoutes.of[IO] {
      case req @ POST -> Root / "mcp" =>
        req.as[Json].flatMap { requestJson =>
          val id = (requestJson \\ "id").headOption
          val method = (requestJson \\ "method").headOption.flatMap(_.asString)
          method match {
            case Some("tools/list") =>
              Ok(generateToolListResponse(id))
            case Some("tools/call") =>
              val toolName = (requestJson \\ "params").headOption.flatMap(_.asObject).flatMap(_("name")).flatMap(_.asString)
              val arguments = (requestJson \\ "params").headOption.flatMap(_.asObject).flatMap(_("arguments"))
              Ok(generateToolCallResponse(id, toolName.getOrElse("unknown"), arguments))
            case _ =>
              BadRequest(generateErrorResponse(id, Json.fromString("Unknown method")))
          }
        }.handleErrorWith { error =>
          IO.println(s"Mock MCP Server error: ${error.getMessage}") *>
          InternalServerError(generateErrorResponse(None, Json.fromString("Internal server error")))
        }
    }
    
    EmberServerBuilder.default[IO]
      .withHost(ipv4"0.0.0.0")
      .withPort(Port.fromInt(port).getOrElse(throw new IllegalArgumentException(s"Invalid port: $port")))
      .withHttpApp(routes.orNotFound)
      .build
      .map(_ => ())
  }
  
  /**
   * Generate a proper JSON-RPC response for tool list.
   */
  private def generateToolListResponse(id: Option[Json]): Json = {
    Json.obj(
      "jsonrpc" -> Json.fromString("2.0"),
      "id" -> id.getOrElse(Json.Null),
      "result" -> generateToolList()
    )
  }

  /**
   * Generate a proper JSON-RPC response for tool calls.
   */
  private def generateToolCallResponse(id: Option[Json], toolName: String, arguments: Option[Json]): Json = {
    Json.obj(
      "jsonrpc" -> Json.fromString("2.0"),
      "id" -> id.getOrElse(Json.Null),
      "result" -> handleToolCall(toolName, arguments)
    )
  }

  /**
   * Generate a proper JSON-RPC error response.
   */
  private def generateErrorResponse(id: Option[Json], error: Json): Json = {
    Json.obj(
      "jsonrpc" -> Json.fromString("2.0"),
      "id" -> id.getOrElse(Json.Null),
      "error" -> Json.obj(
        "code" -> Json.fromInt(-32601),
        "message" -> error
      )
    )
  }

  /**
   * Generate a list of mock tools that simulate accommodation search capabilities.
   */
  private def generateToolList(): Json = {
    val tools = List(
      Json.obj(
        "name" -> Json.fromString("airbnb_search"),
        "description" -> Json.fromString("Search Airbnb for vacation rentals with real-time availability"),
        "inputSchema" -> Json.obj(
          "type" -> Json.fromString("object"),
          "properties" -> Json.obj(
            "location" -> Json.obj(
              "type" -> Json.fromString("string"),
              "description" -> Json.fromString("Location to search for accommodations")
            ),
            "checkIn" -> Json.obj(
              "type" -> Json.fromString("string"),
              "description" -> Json.fromString("Check-in date in YYYY-MM-DD format")
            ),
            "checkOut" -> Json.obj(
              "type" -> Json.fromString("string"),
              "description" -> Json.fromString("Check-out date in YYYY-MM-DD format")
            ),
            "travelers" -> Json.obj(
              "type" -> Json.fromString("integer"),
              "description" -> Json.fromString("Number of travelers")
            )
          ),
          "required" -> Json.arr(Json.fromString("location"), Json.fromString("checkIn"), Json.fromString("checkOut"), Json.fromString("travelers"))
        )
      ),
      Json.obj(
        "name" -> Json.fromString("booking_search"),
        "description" -> Json.fromString("Search major booking platforms for hotels and accommodations"),
        "inputSchema" -> Json.obj(
          "type" -> Json.fromString("object"),
          "properties" -> Json.obj(
            "location" -> Json.obj("type" -> Json.fromString("string")),
            "checkIn" -> Json.obj("type" -> Json.fromString("string")),
            "checkOut" -> Json.obj("type" -> Json.fromString("string")),
            "travelers" -> Json.obj("type" -> Json.fromString("integer"))
          ),
          "required" -> Json.arr(Json.fromString("location"), Json.fromString("checkIn"), Json.fromString("checkOut"), Json.fromString("travelers"))
        )
      ),
      Json.obj(
        "name" -> Json.fromString("hotel_search"),
        "description" -> Json.fromString("Search specialized hotel booking engines"),
        "inputSchema" -> Json.obj(
          "type" -> Json.fromString("object"),
          "properties" -> Json.obj(
            "location" -> Json.obj("type" -> Json.fromString("string")),
            "checkIn" -> Json.obj("type" -> Json.fromString("string")),
            "checkOut" -> Json.obj("type" -> Json.fromString("string")),
            "travelers" -> Json.obj("type" -> Json.fromString("integer"))
          ),
          "required" -> Json.arr(Json.fromString("location"), Json.fromString("checkIn"), Json.fromString("checkOut"), Json.fromString("travelers"))
        )
      )
    )
    
    Json.obj(
      "tools" -> tools.asJson
    )
  }
  
  /**
   * Handle tool calls and return mock accommodation search results.
   */
  private def handleToolCall(toolName: String, arguments: Option[Json]): Json = {
    val args = arguments.flatMap(_.asObject).getOrElse(JsonObject.empty)
    val location = args("location").flatMap(_.asString).getOrElse("Unknown Location")
    val checkIn = args("checkIn").flatMap(_.asString).getOrElse("2024-06-15")
    val checkOut = args("checkOut").flatMap(_.asString).getOrElse("2024-06-18")
    val travelers = args("travelers").flatMap(_.asNumber).flatMap(_.toInt).getOrElse(2)
    
    val results = toolName match {
      case "airbnb_search" => generateAirbnbResults(location, checkIn, checkOut, travelers)
      case "booking_search" => generateBookingResults(location, checkIn, checkOut, travelers)
      case "hotel_search" => generateHotelResults(location, checkIn, checkOut, travelers)
      case _ => Json.obj("error" -> Json.fromString(s"Unknown tool: $toolName"))
    }
    
    Json.obj(
      "content" -> Json.arr(
        Json.obj(
          "type" -> Json.fromString("text"),
          "text" -> Json.fromString(results.noSpaces)
        )
      )
    )
  }
  
  private def generateAirbnbResults(location: String, checkIn: String, checkOut: String, travelers: Int): Json = {
    val airbnbProperties = List(
      Map(
        "name" -> s"Charming Apartment in $location",
        "type" -> "Airbnb", 
        "priceRange" -> s"$${80 + travelers * 20}-$${120 + travelers * 30}/night",
        "rating" -> "4.8",
        "bookingLink" -> s"https://airbnb.com/rooms/${Random.nextInt(10000000)}"
      ),
      Map(
        "name" -> s"Modern Loft in $location",
        "type" -> "Airbnb", 
        "priceRange" -> s"$${100 + travelers * 25}-$${150 + travelers * 35}/night",
        "rating" -> "4.9",
        "bookingLink" -> s"https://airbnb.com/rooms/${Random.nextInt(10000000)}"
      ),
      Map(
        "name" -> s"Cozy Studio in $location",
        "type" -> "Airbnb",
        "priceRange" -> s"$${60 + travelers * 15}-$${90 + travelers * 20}/night",
        "rating" -> "4.7",
        "bookingLink" -> s"https://airbnb.com/rooms/${Random.nextInt(10000000)}"
      )
    )
    
    Json.obj(
      "accommodations" -> airbnbProperties.map(_.asJson).asJson,
      "location" -> location.asJson,
      "checkIn" -> checkIn.asJson,
      "checkOut" -> checkOut.asJson,
      "travelers" -> travelers.asJson,
      "source" -> "airbnb_search".asJson
    )
  }
  
  private def generateBookingResults(location: String, checkIn: String, checkOut: String, travelers: Int): Json = {
    val bookingProperties = List(
      Map(
        "name" -> s"Grand Hotel $location",
        "type" -> "Hotel",
        "priceRange" -> s"$${120 + travelers * 30}-$${180 + travelers * 40}/night",
        "rating" -> "4.6",
        "bookingLink" -> s"https://booking.com/hotel/${location.toLowerCase.replace(" ", "-")}/${Random.nextInt(10000)}.html"
      ),
      Map(
        "name" -> s"City Center Inn $location",
        "type" -> "Hotel",
        "priceRange" -> s"$${90 + travelers * 20}-$${140 + travelers * 30}/night",
        "rating" -> "4.5",
        "bookingLink" -> s"https://booking.com/hotel/${location.toLowerCase.replace(" ", "-")}/${Random.nextInt(10000)}.html"
      ),
      Map(
        "name" -> s"Boutique Stay $location",
        "type" -> "Guesthouse",
        "priceRange" -> s"$${70 + travelers * 15}-$${110 + travelers * 25}/night",
        "rating" -> "4.8",
        "bookingLink" -> s"https://booking.com/hotel/${location.toLowerCase.replace(" ", "-")}/${Random.nextInt(10000)}.html"
      )
    )
    
    Json.obj(
      "accommodations" -> bookingProperties.map(_.asJson).asJson,
      "location" -> location.asJson,
      "checkIn" -> checkIn.asJson,
      "checkOut" -> checkOut.asJson,
      "travelers" -> travelers.asJson,
      "source" -> "booking_search".asJson
    )
  }
  
  private def generateHotelResults(location: String, checkIn: String, checkOut: String, travelers: Int): Json = {
    val hotelProperties = List(
      Map(
        "name" -> s"Luxury Resort $location",
        "type" -> "Resort",
        "priceRange" -> s"$${200 + travelers * 50}-$${300 + travelers * 60}/night",
        "rating" -> "5.0",
        "bookingLink" -> s"https://hotels.com/hotel/${location.toLowerCase.replace(" ", "-")}/${Random.nextInt(10000)}.html"
      ),
      Map(
        "name" -> s"Business Hotel $location",
        "type" -> "Business Hotel",
        "priceRange" -> s"$${110 + travelers * 25}-$${160 + travelers * 35}/night",
        "rating" -> "4.4",
        "bookingLink" -> s"https://hotels.com/hotel/${location.toLowerCase.replace(" ", "-")}/${Random.nextInt(10000)}.html"
      )
    )
    
    Json.obj(
      "accommodations" -> hotelProperties.map(_.asJson).asJson,
      "location" -> location.asJson,
      "checkIn" -> checkIn.asJson,
      "checkOut" -> checkOut.asJson,
      "travelers" -> travelers.asJson,
      "source" -> "hotel_search".asJson
    )
  }
}

/**
 * Main class for running the Mock MCP Server as a standalone application.
 */
object MockMCPServerMain extends App {
  val port = if (args.length > 0) args(0).toInt else 9012
  
  println(s"Starting Mock MCP Server on port $port...")
  
  val program = MockMCPServer.startServer(port).use { _ =>
    IO.println(s"Mock MCP Server is running on port $port. Press Ctrl+C to stop.") *>
    IO.never
  }
  
  // Run the server
  import cats.effect.unsafe.implicits.global
  try {
    program.unsafeRunSync()
  } catch {
    case _: InterruptedException =>
      println("Mock MCP Server stopped.")
  }
}