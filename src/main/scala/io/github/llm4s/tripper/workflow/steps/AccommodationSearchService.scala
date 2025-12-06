package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import cats.implicits._
import io.circe.parser.decode
import io.circe.{Decoder, Json}
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.logging.TripperLogger
import io.github.llm4s.tripper.mcp.{MCPToolRegistry, RateLimiter}
import org.llm4s.llmconnect.model.{Conversation, CompletionOptions}
import org.llm4s.llmconnect.model.Completion

import scala.concurrent.duration.*

/**
 * Service for searching accommodations using MCP tools with graceful fallback to mock provider.
 * Implements conversational tool calling for accommodation search (Airbnb, etc.) and
 * provides robust error handling with fallback to mock data when MCP tools are unavailable.
 */
object AccommodationSearchService {

  /**
   * Default timeout for accommodation search operations.
   */
  val DEFAULT_SEARCH_TIMEOUT: FiniteDuration = 3.minutes

  /**
   * Search accommodations for multiple locations using MCP tools with fallback to mock provider.
   * 
   * @param searchRequests List of accommodation search requests
   * @param clients Pre-configured LLM clients for tool calling
   * @param mcpToolRegistry Registry for MCP accommodation tools
   * @return IO containing list of found accommodations
   */
  def searchAccommodationsWithMCPTools(
    searchRequests: List[AccommodationSearchRequest],
    clients: ConfiguredClients,
    mcpToolRegistry: MCPToolRegistry,
    toolRateLimiters: Map[String, RateLimiter]
  ): IO[List[Stay]] = {
    for {
      logger <- TripperLogger.forWorkflow[IO]
      _ <- logger.debug(s"Starting MCP-enabled accommodation search for ${searchRequests.length} requests")
      
      // Attempt MCP tool search with fallback handled in individual searches
      mcpResults <- searchRequests.parTraverse { request =>
        searchSingleAccommodationWithMCPTools(request, clients, mcpToolRegistry, toolRateLimiters)
      }
      
      // Flatten results - now always List[List[Stay]] from parTraverse
      flattenedResults = mcpResults.flatten
      
      _ <- logger.debug(s"Successfully completed MCP-enabled accommodation search")
      
    } yield flattenedResults
  }

  /**
   * Search for accommodations for a single location using MCP tools with fallback.
   * 
   * @param request Single accommodation search request
   * @param clients Pre-configured LLM clients for tool calling
   * @param mcpToolRegistry Registry for MCP accommodation tools
   * @return IO containing list of found accommodations
   */
  private def searchSingleAccommodationWithMCPTools(
    request: AccommodationSearchRequest,
    clients: ConfiguredClients,
    mcpToolRegistry: MCPToolRegistry,
    toolRateLimiters: Map[String, RateLimiter]
  ): IO[List[Stay]] = {
    for {
      logger <- TripperLogger.forWorkflow[IO]
      _ <- logger.debug(s"Searching accommodations in ${request.location} with MCP tools")
      
      // Get MCP tools for CompletionOptions
      completionOptions <- mcpToolRegistry.getCompletionOptions
      _ <- logger.debug(s"Retrieved ${completionOptions.tools.length} MCP tools for accommodation search")
      
      // Build accommodation search prompt
      prompt = AccommodationSearchPrompt.buildAccommodationSearchPrompt(request)
      _ <- logger.debug(s"Built accommodation search prompt for ${request.location}")
      
      // Call LLM with tools and timeout
      result <- callAccommodationSearchLLMWithTools(prompt, clients, completionOptions, mcpToolRegistry, toolRateLimiters)
        .timeout(DEFAULT_SEARCH_TIMEOUT)
      _ <- logger.debug(s"Received MCP-enabled accommodation search response for ${request.location}")
      
      // Parse structured output
      stays <- parseAccommodationSearchResponse(result, request)
      
      _ <- logger.debug(s"Successfully parsed ${stays.length} accommodations for ${request.location}")
      
    } yield stays
  }.handleErrorWith { error =>
    TripperLogger.forWorkflow[IO].flatMap { logger =>
      logger.warn(s"MCP tool search failed for ${request.location}, falling back to mock: ${error.getMessage}") *>
      MockAccommodationProvider.searchAccommodations(
        request.location, 
        request.checkIn, 
        request.checkOut, 
        request.travelers
      )
    }
  }

  /**
   * Call the accommodation search LLM with the search prompt and MCP tools.
   * Uses conversational tool calling to handle accommodation search requests.
   * 
   * @param prompt The accommodation search prompt
   * @param clients Pre-configured LLM clients
   * @param completionOptions CompletionOptions with MCP tools
   * @param mcpToolRegistry Registry for executing MCP tools
   * @return IO containing final LLM response string after tool calling
   */
  private def callAccommodationSearchLLMWithTools(
    prompt: String, 
    clients: ConfiguredClients, 
    completionOptions: CompletionOptions,
    mcpToolRegistry: MCPToolRegistry,
    toolRateLimiters: Map[String, RateLimiter]
  ): IO[String] = {
    // Create enhanced CompletionOptions with tools
    val enhancedOptions = clients.plannerOptions.copy(tools = completionOptions.tools)
    
    val userMessage = org.llm4s.llmconnect.model.UserMessage(prompt)
    val conversation = Conversation(List(
      org.llm4s.llmconnect.model.SystemMessage(AccommodationSearchPrompt.getAccommodationSearcherSystemMessage),
      userMessage
    ))
    
    // Start conversational tool calling
    for {
      logger <- TripperLogger.forWorkflow[IO]
      _ <- logger.debug(s"Starting MCP tool-enabled accommodation search conversation")
      
      // Initial call with tools
      completion <- IO.fromEither(
        clients.plannerClient.complete(conversation, enhancedOptions)
          .left.map(err => new RuntimeException(err.toString))
      )
      
      // Handle tool calls if present
      finalResponse <- handleAccommodationToolCalling(completion, prompt, clients, completionOptions, mcpToolRegistry, toolRateLimiters)
      
    } yield finalResponse
  }

  /**
   * Handle conversational tool calling for accommodation search.
   * Processes tool calls and continues conversation until final response.
   * 
   * @param completion Current LLM completion
   * @param prompt Original prompt for conversation context
   * @param clients Pre-configured LLM clients
   * @param completionOptions CompletionOptions with MCP tools
   * @param mcpToolRegistry Registry for executing MCP tools
   * @return IO containing final response string
   */
  private def handleAccommodationToolCalling(
    completion: Completion, 
    prompt: String,
    clients: ConfiguredClients,
    completionOptions: CompletionOptions,
    mcpToolRegistry: MCPToolRegistry,
    toolRateLimiters: Map[String, RateLimiter]
  ): IO[String] = {
    val maxIterations = 5 // Prevent infinite loops
    
    def iterate(currentCompletion: Completion, conversation: List[org.llm4s.llmconnect.model.Message], iteration: Int): IO[String] = {
      if (iteration >= maxIterations) {
        IO.delay {
          println(s"Accommodation tool calling reached max iterations ($maxIterations), returning current response")
          currentCompletion.toString
        }
      } else {
        currentCompletion.message match {
          case assistantMsg: org.llm4s.llmconnect.model.AssistantMessage if assistantMsg.toolCalls.nonEmpty =>
            executeAccommodationToolCalls(assistantMsg.toolCalls.toList, mcpToolRegistry, toolRateLimiters).flatMap { toolResults =>
              val toolMessages = toolResults.map { case (toolCall, result) =>
                org.llm4s.llmconnect.model.ToolMessage(
                  toolCallId = toolCall.id,
                  content = result
                )
              }
              
              // Append the assistant message with tool calls, then the tool results
              val updatedConversation = (conversation :+ assistantMsg) ++ toolMessages
              
              // Continue conversation with tool results
              for {
                logger <- TripperLogger.forWorkflow[IO]
                _ <- logger.debug(s"Continuing accommodation search conversation with ${toolMessages.length} tool results")
                
                nextCompletion <- IO.fromEither(
                  clients.plannerClient.complete(
                    Conversation(updatedConversation),
                    clients.plannerOptions.copy(tools = completionOptions.tools)
                  ).left.map(err => new RuntimeException(err.toString))
                )
                
                result <- iterate(nextCompletion, updatedConversation, iteration + 1)
              } yield result
            }
          case _ =>
            // No tool calls, return final response - extract actual message content
            IO.pure(currentCompletion.message.content)
        }
      }
    }
    
    // Start with initial conversation (without the first assistant message - iterate will add it)
    val initialConversation = List(
      org.llm4s.llmconnect.model.SystemMessage(AccommodationSearchPrompt.getAccommodationSearcherSystemMessage),
      org.llm4s.llmconnect.model.UserMessage(prompt)
    )
    
    iterate(completion, initialConversation, 0)
  }

  /**
   * Execute multiple accommodation tool calls via MCPToolRegistry.
   * 
   * @param toolCalls List of tool calls to execute
   * @param mcpToolRegistry Registry for executing tools
   * @return IO containing list of (toolCall, result) pairs
   */
  private def executeAccommodationToolCalls(
    toolCalls: List[org.llm4s.llmconnect.model.ToolCall],
    mcpToolRegistry: MCPToolRegistry,
    toolRateLimiters: Map[String, RateLimiter]
  ): IO[List[(org.llm4s.llmconnect.model.ToolCall, String)]] = {
    
    def executeSingleToolCall(toolCall: org.llm4s.llmconnect.model.ToolCall): IO[(org.llm4s.llmconnect.model.ToolCall, String)] = {
      for {
        logger <- TripperLogger.forWorkflow[IO]
        _ <- logger.debug(s"Executing accommodation tool call: ${toolCall.name} with ID: ${toolCall.id}")
        
        // Get the tool from registry
        tools <- mcpToolRegistry.getTools
        toolOpt = tools.find(_.name == toolCall.name)
        
        result <- toolOpt match {
          case Some(toolFunction) =>
            // Execute the tool via the ToolFunction interface
            for {
              logger <- TripperLogger.forWorkflow[IO]
              _ <- toolRateLimiters.get(toolCall.name) match {
                case Some(rateLimiter) => rateLimiter.acquire
                case None =>
                  logger.warn(s"No rate limiter configured for tool '${toolCall.name}', proceeding without throttling")
              }
              result <- IO.delay {
                try {
                  // Convert arguments to ujson.Value for tool execution
                  val argsJson = ujson.read(toolCall.arguments.render())
                  toolFunction.execute(argsJson) match {
                    case Right(result) =>
                      result.render()
                    case Left(error) =>
                      s"Tool execution failed: $error"
                  }
                } catch {
                  case ex: Exception =>
                    s"Tool execution error: ${ex.getMessage}"
                }
              }
              _ <- result match {
                case r if r.contains("failed") || r.contains("error") =>
                  logger.warn(s"Accommodation tool ${toolCall.name} execution failed: $result")
                case _ =>
                  logger.debug(s"Accommodation tool ${toolCall.name} executed successfully")
              }
            } yield result
          case None =>
            for {
              logger <- TripperLogger.forWorkflow[IO]
              _ <- logger.warn(s"Accommodation tool ${toolCall.name} not found in registry")
            } yield s"Tool '${toolCall.name}' not found"
        }
        
      } yield (toolCall, result)
    }.handleErrorWith { error =>
      TripperLogger.forWorkflow[IO].flatMap { logger =>
        logger.error(s"Failed to execute accommodation tool call: ${error.getMessage}") *>
        IO.pure((toolCall, s"Tool execution failed: ${error.getMessage}"))
      }
    }
    
    // Execute all tool calls in parallel
    toolCalls.parTraverse(executeSingleToolCall)
  }

  /**
   * Parse structured output from LLM accommodation search response.
   * Handles both direct accommodation arrays and MCP tool response formats.
   * 
   * @param response The LLM response string
   * @param originalRequest The original search request for context
   * @return IO containing parsed list of Stay objects
   */
  private def parseAccommodationSearchResponse(response: String, originalRequest: AccommodationSearchRequest): IO[List[Stay]] = {
    IO.delay {
      try {
        // Try to extract JSON array or object from the response
        val arrayMatch = """\[[\s\S]*\]""".r.findFirstIn(response)
        val objMatch   = """\{[\s\S]*\}""".r.findFirstIn(response)

        (arrayMatch orElse objMatch) match {
          case Some(jsonStr) =>
            // First try to parse as direct accommodation array
            decode[List[StayResponse]](jsonStr) match {
              case Right(stayResponses) =>
                stayResponses.map { stayResponse =>
                  Stay(
                    location = originalRequest.location,
                    checkIn = originalRequest.checkIn,
                    checkOut = originalRequest.checkOut,
                    accommodationType = stayResponse.accommodationType,
                    name = stayResponse.name,
                    bookingLink = stayResponse.bookingLink,
                    priceRange = stayResponse.priceRange
                  )
                }
              case Left(_) =>
                // Try to parse as MCP tool response format (object)
                parseMCPToolResponse(jsonStr, originalRequest)
            }
          case None =>
            // No JSON found, fallback to mock data
            println(s"No JSON found in accommodation search response, using mock data")
            MockAccommodationProvider.generateMockStays(
              originalRequest.location,
              originalRequest.checkIn,
              originalRequest.checkOut,
              originalRequest.travelers
            )
        }
      } catch {
        case ex: Exception =>
          println(s"Error parsing accommodation search response: ${ex.getMessage}")
          // Fallback to mock data
          MockAccommodationProvider.generateMockStays(
            originalRequest.location,
            originalRequest.checkIn,
            originalRequest.checkOut,
            originalRequest.travelers
          )
      }
    }
  }

  /**
   * Parse MCP tool response format that contains accommodations array.
   */
  private def parseMCPToolResponse(jsonStr: String, originalRequest: AccommodationSearchRequest): List[Stay] = {
    decode[Json](jsonStr) match {
      case Right(json) =>
        // Try to extract accommodations from various MCP response formats
        val accommodationsCursor = json.hcursor.downField("accommodations")
        
        accommodationsCursor.as[List[Json]] match {
          case Right(accommodations) =>
            accommodations.flatMap { accommodationJson =>
              parseMCPAccommodation(accommodationJson, originalRequest)
            }
          case Left(_) =>
            // Try to extract from content field (MCP tool result format)
            json.hcursor.downField("content").downArray.as[String] match {
              case Right(contentStr) =>
                // Try to parse the content string as JSON
                """\{[\s\S]*\}""".r.findFirstIn(contentStr) match {
                  case Some(nestedJson) =>
                    decode[Json](nestedJson) match {
                      case Right(nestedJsonObj) =>
                        nestedJsonObj.hcursor.downField("accommodations").as[List[Json]] match {
                          case Right(nestedAccommodations) =>
                            nestedAccommodations.flatMap { accommodationJson =>
                              parseMCPAccommodation(accommodationJson, originalRequest)
                            }
                          case Left(_) =>
                            println(s"Could not find accommodations in nested MCP response")
                            MockAccommodationProvider.generateMockStays(
                              originalRequest.location,
                              originalRequest.checkIn,
                              originalRequest.checkOut,
                              originalRequest.travelers
                            )
                        }
                      case Left(_) =>
                        println(s"Failed to parse nested JSON from MCP content")
                        MockAccommodationProvider.generateMockStays(
                          originalRequest.location,
                          originalRequest.checkIn,
                          originalRequest.checkOut,
                          originalRequest.travelers
                        )
                    }
                  case None =>
                    println(s"No JSON found in MCP content string")
                    MockAccommodationProvider.generateMockStays(
                      originalRequest.location,
                      originalRequest.checkIn,
                      originalRequest.checkOut,
                      originalRequest.travelers
                    )
                }
              case Left(_) =>
                println(s"Could not extract content from MCP response")
                MockAccommodationProvider.generateMockStays(
                  originalRequest.location,
                  originalRequest.checkIn,
                  originalRequest.checkOut,
                  originalRequest.travelers
                )
            }
        }
      case Left(error) =>
        println(s"Failed to parse MCP tool response as JSON: $error")
        MockAccommodationProvider.generateMockStays(
          originalRequest.location,
          originalRequest.checkIn,
          originalRequest.checkOut,
          originalRequest.travelers
        )
    }
  }

  /**
   * Parse a single accommodation from MCP response format.
   */
  private def parseMCPAccommodation(accommodationJson: Json, originalRequest: AccommodationSearchRequest): Option[Stay] = {
    val cursor = accommodationJson.hcursor
    
    for {
      name <- cursor.downField("name").as[String].toOption
      accommodationTypeStr <- cursor.downField("type").as[String].toOption
      accommodationType <- parseAccommodationType(accommodationTypeStr)
      priceRange <- cursor.downField("priceRange").as[String].toOption
      bookingLink <- cursor.downField("bookingLink").as[String].toOption
    } yield {
      Stay(
        location = originalRequest.location,
        checkIn = originalRequest.checkIn,
        checkOut = originalRequest.checkOut,
        accommodationType = accommodationType,
        name = Some(name),
        bookingLink = Some(bookingLink),
        priceRange = Some(priceRange)
      )
    }
  }

  /**
   * Parse accommodation type string to domain enum.
   */
  private def parseAccommodationType(typeStr: String): Option[AccommodationType] = {
    typeStr.toLowerCase match {
      case "hotel" => Some(AccommodationType.Hotel)
      case "airbnb" => Some(AccommodationType.Airbnb)
      case "hostel" => Some(AccommodationType.Hostel)
      case "apartment" => Some(AccommodationType.Apartment)
      case "guesthouse" => Some(AccommodationType.Guesthouse)
      case _ => Some(AccommodationType.Other)
    }
  }

  /**
   * Result of a tool call execution.
   */
  private case class ToolCallResult(toolCallId: String, content: String)

  /**
   * Intermediate case class for parsing LLM response.
   */
  private case class StayResponse(
    accommodationType: AccommodationType,
    name: Option[String],
    bookingLink: Option[String],
    priceRange: Option[String]
  )

  /**
   * JSON decoder for StayResponse.
   */
  private implicit val stayResponseDecoder: Decoder[StayResponse] = Decoder.forProduct4(
    "accommodationType", "name", "bookingLink", "priceRange"
  )(StayResponse.apply)

  /**
   * JSON decoder for AccommodationType.
   */
  private implicit val accommodationTypeDecoder: Decoder[AccommodationType] = Decoder.decodeString.emap {
    case "Hotel"      => Right(AccommodationType.Hotel)
    case "Hostel"     => Right(AccommodationType.Hostel)
    case "Airbnb"     => Right(AccommodationType.Airbnb)
    case "Apartment"  => Right(AccommodationType.Apartment)
    case "Guesthouse" => Right(AccommodationType.Guesthouse)
    case "Other"      => Right(AccommodationType.Other)
    case other        => Left(s"Unknown accommodation type: $other")
  }
}
