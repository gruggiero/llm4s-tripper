package io.github.llm4s.tripper.mcp

import cats.effect.IO
import cats.effect.kernel.Resource
import org.http4s._
import org.http4s.dsl.io._
import org.http4s.circe._
import org.http4s.circe.CirceEntityDecoder._
import org.http4s.implicits._
import org.http4s.ember.server.EmberServerBuilder
import com.comcast.ip4s.{ipv4, Port}
import io.circe._
import io.circe.generic.semiauto._
import io.circe.syntax._

/**
 * Mock MCP server that provides accommodation search tools.
 * Implements the MCP protocol with realistic accommodation data.
 */
class MockMCPServer(
  port: Int
) {
  
  /**
   * JSON-RPC request/response models for MCP protocol.
   */
  case class JSONRPCRequest(
    jsonrpc: String = "2.0",
    id: Option[Json] = None,
    method: String,
    params: Option[Json] = None
  )
  
  object JSONRPCRequest {
    implicit val encoder: Encoder[JSONRPCRequest] = deriveEncoder[JSONRPCRequest]
    implicit val decoder: Decoder[JSONRPCRequest] = deriveDecoder[JSONRPCRequest]
  }
  
  case class JSONRPCResponse(
    jsonrpc: String = "2.0",
    id: Option[Json] = None,
    result: Option[Json] = None,
    error: Option[JSONRPCError] = None
  )
  
  object JSONRPCResponse {
    implicit val encoder: Encoder[JSONRPCResponse] = deriveEncoder[JSONRPCResponse]
  }
  
  case class JSONRPCError(
    code: Int,
    message: String,
    data: Option[Json] = None
  )
  
  object JSONRPCError {
    implicit val encoder: Encoder[JSONRPCError] = deriveEncoder[JSONRPCError]
  }
  
  /**
   * MCP tool definitions for accommodation search.
   */
  case class MCPToolDefinition(
    name: String,
    description: String,
    inputSchema: Json
  )
  
  object MCPToolDefinition {
    implicit val encoder: Encoder[MCPToolDefinition] = deriveEncoder[MCPToolDefinition]
  }
  
  case class MCPToolListResponse(
    tools: List[MCPToolDefinition]
  )
  
  object MCPToolListResponse {
    implicit val encoder: Encoder[MCPToolListResponse] = deriveEncoder[MCPToolListResponse]
  }
  
  case class MCPToolResult(
    content: List[MCPContent],
    isError: Option[Boolean] = None
  )
  
  object MCPToolResult {
    implicit val encoder: Encoder[MCPToolResult] = deriveEncoder[MCPToolResult]
  }
  
  /**
   * Generate realistic accommodation data for different locations.
   */
  private def generateAirbnbResults(location: String, checkIn: String, checkOut: String, travelers: Int): Json = {
    val airbnbProperties = List(
      Map(
        "name" -> s"Charming Apartment in $location",
        "type" -> "Airbnb",
        "priceRange" -> s"$${80 + travelers * 20}-$${120 + travelers * 30}/night",
        "rating" -> "4.8",
        "bookingLink" -> s"https://airbnb.com/rooms/${scala.util.Random.nextInt(10000000)}"
      ),
      Map(
        "name" -> s"Modern Loft in $location",
        "type" -> "Airbnb", 
        "priceRange" -> s"$${100 + travelers * 25}-$${150 + travelers * 35}/night",
        "rating" -> "4.9",
        "bookingLink" -> s"https://airbnb.com/rooms/${scala.util.Random.nextInt(10000000)}"
      ),
      Map(
        "name" -> s"Cozy Studio in $location",
        "type" -> "Airbnb",
        "priceRange" -> s"$${60 + travelers * 15}-$${90 + travelers * 20}/night",
        "rating" -> "4.7",
        "bookingLink" -> s"https://airbnb.com/rooms/${scala.util.Random.nextInt(10000000)}"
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
        "bookingLink" -> s"https://booking.com/hotel/${location.toLowerCase.replace(" ", "-")}/${scala.util.Random.nextInt(10000)}.html"
      ),
      Map(
        "name" -> s"City Center Inn $location",
        "type" -> "Hotel",
        "priceRange" -> s"$${90 + travelers * 20}-$${140 + travelers * 30}/night",
        "rating" -> "4.5",
        "bookingLink" -> s"https://booking.com/hotel/${location.toLowerCase.replace(" ", "-")}/${scala.util.Random.nextInt(10000)}.html"
      ),
      Map(
        "name" -> s"Boutique Stay $location",
        "type" -> "Guesthouse",
        "priceRange" -> s"$${70 + travelers * 15}-$${110 + travelers * 25}/night",
        "rating" -> "4.8",
        "bookingLink" -> s"https://booking.com/hotel/${location.toLowerCase.replace(" ", "-")}/${scala.util.Random.nextInt(10000)}.html"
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
        "type" -> "Hotel",
        "priceRange" -> s"$${200 + travelers * 50}-$${300 + travelers * 60}/night",
        "rating" -> "5.0",
        "bookingLink" -> s"https://hotels.com/hotel/${location.toLowerCase.replace(" ", "-")}/${scala.util.Random.nextInt(10000)}.html"
      ),
      Map(
        "name" -> s"Business Hotel $location",
        "type" -> "Hotel",
        "priceRange" -> s"$${110 + travelers * 25}-$${160 + travelers * 35}/night",
        "rating" -> "4.4",
        "bookingLink" -> s"https://hotels.com/hotel/${location.toLowerCase.replace(" ", "-")}/${scala.util.Random.nextInt(10000)}.html"
      ),
      Map(
        "name" -> s"Budget Hostel $location",
        "type" -> "Hostel",
        "priceRange" -> s"$${30 + travelers * 10}-$${60 + travelers * 15}/night",
        "rating" -> "4.2",
        "bookingLink" -> s"https://hotels.com/hotel/${location.toLowerCase.replace(" ", "-")}/${scala.util.Random.nextInt(10000)}.html"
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
  
  /**
   * Handle tool invocation requests.
   */
  private def handleToolInvocation(toolName: String, arguments: Json): Json = {
    toolName match {
      case "airbnb_search" =>
        val location = arguments.hcursor.downField("location").as[String].getOrElse("Unknown")
        val checkIn = arguments.hcursor.downField("checkIn").as[String].getOrElse("2024-06-15")
        val checkOut = arguments.hcursor.downField("checkOut").as[String].getOrElse("2024-06-18")
        val travelers = arguments.hcursor.downField("travelers").as[Int].getOrElse(2)
        
        generateAirbnbResults(location, checkIn, checkOut, travelers)
        
      case "booking_search" =>
        val location = arguments.hcursor.downField("location").as[String].getOrElse("Unknown")
        val checkIn = arguments.hcursor.downField("checkIn").as[String].getOrElse("2024-06-15")
        val checkOut = arguments.hcursor.downField("checkOut").as[String].getOrElse("2024-06-18")
        val travelers = arguments.hcursor.downField("travelers").as[Int].getOrElse(2)
        
        generateBookingResults(location, checkIn, checkOut, travelers)
        
      case "hotel_search" =>
        val location = arguments.hcursor.downField("location").as[String].getOrElse("Unknown")
        val checkIn = arguments.hcursor.downField("checkIn").as[String].getOrElse("2024-06-15")
        val checkOut = arguments.hcursor.downField("checkOut").as[String].getOrElse("2024-06-18")
        val travelers = arguments.hcursor.downField("travelers").as[Int].getOrElse(2)
        
        generateHotelResults(location, checkIn, checkOut, travelers)
        
      case _ =>
        Json.obj(
          "error" -> s"Unknown tool: $toolName".asJson,
          "content" -> Json.arr()
        )
    }
  }
  
  /**
   * Define the available tools.
   */
  private def getAvailableTools: List[MCPToolDefinition] = List(
    MCPToolDefinition(
      name = "airbnb_search",
      description = "Search Airbnb for vacation rentals and accommodations",
      inputSchema = Json.obj(
        "type" -> "object".asJson,
        "properties" -> Json.obj(
          "location" -> Json.obj(
            "type" -> "string".asJson,
            "description" -> "Location to search for accommodations".asJson
          ),
          "checkIn" -> Json.obj(
            "type" -> "string".asJson,
            "description" -> "Check-in date (YYYY-MM-DD)".asJson
          ),
          "checkOut" -> Json.obj(
            "type" -> "string".asJson,
            "description" -> "Check-out date (YYYY-MM-DD)".asJson
          ),
          "travelers" -> Json.obj(
            "type" -> "integer".asJson,
            "description" -> "Number of travelers".asJson
          )
        ),
        "required" -> Json.arr("location".asJson, "checkIn".asJson, "checkOut".asJson, "travelers".asJson)
      )
    ),
    MCPToolDefinition(
      name = "booking_search",
      description = "Search booking platforms for hotels and accommodations",
      inputSchema = Json.obj(
        "type" -> "object".asJson,
        "properties" -> Json.obj(
          "location" -> Json.obj(
            "type" -> "string".asJson,
            "description" -> "Location to search for accommodations".asJson
          ),
          "checkIn" -> Json.obj(
            "type" -> "string".asJson,
            "description" -> "Check-in date (YYYY-MM-DD)".asJson
          ),
          "checkOut" -> Json.obj(
            "type" -> "string".asJson,
            "description" -> "Check-out date (YYYY-MM-DD)".asJson
          ),
          "travelers" -> Json.obj(
            "type" -> "integer".asJson,
            "description" -> "Number of travelers".asJson
          )
        ),
        "required" -> Json.arr("location".asJson, "checkIn".asJson, "checkOut".asJson, "travelers".asJson)
      )
    ),
    MCPToolDefinition(
      name = "hotel_search",
      description = "Search specialized hotel booking engines",
      inputSchema = Json.obj(
        "type" -> "object".asJson,
        "properties" -> Json.obj(
          "location" -> Json.obj(
            "type" -> "string".asJson,
            "description" -> "Location to search for accommodations".asJson
          ),
          "checkIn" -> Json.obj(
            "type" -> "string".asJson,
            "description" -> "Check-in date (YYYY-MM-DD)".asJson
          ),
          "checkOut" -> Json.obj(
            "type" -> "string".asJson,
            "description" -> "Check-out date (YYYY-MM-DD)".asJson
          ),
          "travelers" -> Json.obj(
            "type" -> "integer".asJson,
            "description" -> "Number of travelers".asJson
          )
        ),
        "required" -> Json.arr("location".asJson, "checkIn".asJson, "checkOut".asJson, "travelers".asJson)
      )
    )
  )
  
  /**
   * Handle JSON-RPC requests.
   */
  private def handleRequest(request: JSONRPCRequest): IO[JSONRPCResponse] = {
    IO.delay {
      request.method match {
        case "tools/list" =>
          JSONRPCResponse(
            id = request.id,
            result = Some(MCPToolListResponse(getAvailableTools).asJson)
          )
          
        case "tools/call" =>
          request.params match {
            case Some(params) =>
              val toolName = params.hcursor.downField("name").as[String].getOrElse("")
              val arguments = params.hcursor.downField("arguments").as[Json].getOrElse(Json.obj())
              
              val result = handleToolInvocation(toolName, arguments)
              
              JSONRPCResponse(
                id = request.id,
                result = Some(MCPToolResult(
                  content = List(MCPContent("text", Some(result.spaces2), None, None)),
                  isError = Some(false)
                ).asJson)
              )
              
            case None =>
              JSONRPCResponse(
                id = request.id,
                error = Some(JSONRPCError(-32602, "Invalid params"))
              )
          }
          
        case _ =>
          JSONRPCResponse(
            id = request.id,
            error = Some(JSONRPCError(-32601, s"Method not found: ${request.method}"))
          )
      }
    }
  }
  
  /**
   * Create the HTTP routes for the MCP server.
   */
  private val routes = HttpRoutes.of[IO] {
    case req @ Method.POST -> Root =>
      for {
        jsonRequest <- req.as[JSONRPCRequest]
        response <- handleRequest(jsonRequest)
        resp <- Ok(response.asJson)
      } yield resp
  }
  
  /**
   * Start the mock MCP server.
   */
  def start: Resource[IO, Unit] = {
    Port.fromInt(port) match {
      case Some(serverPort) =>
        EmberServerBuilder.default[IO]
          .withHost(ipv4"0.0.0.0")
          .withPort(serverPort)
          .withHttpApp(routes.orNotFound)
          .build
          .map(_ => ())
      case None =>
        Resource.eval(IO.raiseError(new IllegalArgumentException(s"Invalid port: $port")))
    }
  }
}

object MockMCPServer {
  
  /**
   * Create a mock MCP server resource.
   */
  def resource(port: Int = 9011): Resource[IO, MockMCPServer] = {
    Resource.make(
      IO.delay(new MockMCPServer(port))
    )(_ => IO.unit)
  }
  
  /**
   * Create a mock MCP server and start it.
   */
  def startServer(port: Int = 9011): Resource[IO, Unit] = {
    resource(port).flatMap(_.start)
  }
}
