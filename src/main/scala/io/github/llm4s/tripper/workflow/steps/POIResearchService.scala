package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import cats.implicits._
import io.circe.parser.decode
import io.circe.Decoder
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.logging.TripperLogger
import io.github.llm4s.tripper.mcp.{MCPToolRegistry, RateLimiter}
import org.llm4s.llmconnect.model.{Conversation, CompletionOptions}
import org.llm4s.llmconnect.model.Completion

import scala.concurrent.duration.*

/**
 * Service for researching points of interest in parallel using the researcher LLM.
 * Implements semaphore-based concurrency control and proper error handling for individual failures.
 */
object POIResearchService {

  /**
   * Default timeout for individual POI research calls (3 minutes).
   */
  val DEFAULT_RESEARCH_TIMEOUT: FiniteDuration = 3.minutes

  /**
   * Maximum number of concurrent research operations.
   */
  val MAX_CONCURRENT_RESEARCH: Int = 12

  /**
   * Research multiple POIs in parallel with semaphore-based concurrency control.
   * 
   * @param pois List of points of interest to research
   * @param travelers List of travelers for context
   * @param clients Pre-configured LLM clients
   * @return IO containing either error message or list of research findings
   */
  def researchPOIs(
    pois: List[PointOfInterest],
    travelers: List[Traveler],
    clients: ConfiguredClients
  ): IO[Either[String, PointOfInterestFindings]] = {
    for {
      logger <- TripperLogger.forWorkflow[IO]
      _ <- logger.info(s"Starting parallel POI research for ${pois.length} POIs with max ${MAX_CONCURRENT_RESEARCH} concurrent operations")
      
      // Create semaphore for concurrency control
      semaphore <- cats.effect.std.Semaphore[IO](MAX_CONCURRENT_RESEARCH)
      
      // Research POIs in parallel with semaphore control
      results <- pois.parTraverse { poi =>
        researchPOIWithSemaphore(poi, travelers, clients, semaphore)
      }
      
      // Separate successful results from failures
      (failures, successes) = results.partitionEither(identity)
      
      // Log failures but continue with successful results
      _ <- if (failures.nonEmpty) {
        logger.warn(s"${failures.length} POIs failed to research: ${failures.mkString(", ")}")
      } else IO.unit
      
      _ <- logger.info(s"Successfully researched ${successes.length} out of ${pois.length} POIs")
      
    } yield PointOfInterestFindings(successes).asRight
  }.handleErrorWith { error =>
    TripperLogger.forWorkflow[IO].flatMap { logger =>
      logger.error(s"POI research service failed: ${error.getMessage}") *>
      IO.pure(s"POI research service failed: ${error.getMessage}".asLeft)
    }
  }

  /**
   * Research multiple POIs in parallel using MCP tools for enhanced research.
   * Uses tool calling to access real-time data from web search, Wikipedia, and other sources.
   * 
   * @param pois List of points of interest to research
   * @param travelers List of travelers for context
   * @param clients Pre-configured LLM clients
   * @param mcpToolRegistry Registry for MCP tools (web search, Wikipedia, etc.)
   * @return IO containing either error message or list of research findings
   */
  def researchPOIsWithMCPTools(
    pois: List[PointOfInterest],
    travelers: List[Traveler],
    clients: ConfiguredClients,
    mcpToolRegistry: MCPToolRegistry,
    toolRateLimiters: Map[String, RateLimiter]
  ): IO[Either[String, PointOfInterestFindings]] = {
    for {
      logger <- TripperLogger.forWorkflow[IO]
      _ <- logger.info(s"Starting MCP-enhanced POI research for ${pois.length} POIs with max ${MAX_CONCURRENT_RESEARCH} concurrent operations")
      
      // Create semaphore for concurrency control
      semaphore <- cats.effect.std.Semaphore[IO](MAX_CONCURRENT_RESEARCH)
      
      // Research POIs in parallel with semaphore control using MCP tools
      results <- pois.parTraverse { poi =>
        researchPOIWithMCPTools(poi, travelers, clients, mcpToolRegistry, semaphore, toolRateLimiters)
      }
      
      // Separate successful results from failures
      (failures, successes) = results.partitionEither(identity)
      
      // Log failures but continue with successful results
      _ <- if (failures.nonEmpty) {
        logger.warn(s"${failures.length} POIs failed to research: ${failures.mkString(", ")}")
      } else IO.unit
      
      _ <- logger.info(s"Successfully researched ${successes.length} out of ${pois.length} POIs using MCP tools")
      
    } yield PointOfInterestFindings(successes).asRight
  }.handleErrorWith { error =>
    TripperLogger.forWorkflow[IO].flatMap { logger =>
      logger.error(s"MCP-enhanced POI research service failed: ${error.getMessage}") *>
      IO.pure(s"MCP-enhanced POI research service failed: ${error.getMessage}".asLeft)
    }
  }

  /**
   * Research a single POI with semaphore permit management.
   * 
   * @param poi The point of interest to research
   * @param travelers List of travelers for context
   * @param clients Pre-configured LLM clients
   * @param semaphore Semaphore for concurrency control
   * @return IO containing Either error or successful research result
   */
  private def researchPOIWithSemaphore(
    poi: PointOfInterest,
    travelers: List[Traveler],
    clients: ConfiguredClients,
    semaphore: cats.effect.std.Semaphore[IO]
  ): IO[Either[String, ResearchedPointOfInterest]] = {
    // Acquire semaphore permit, execute research, then release permit automatically
    semaphore.permit.use { _ =>
      researchSinglePOI(poi, travelers, clients).attempt.map {
        case Right(result) => Right(result)
        case Left(error) => Left(s"Failed to research ${poi.name}: ${error.getMessage}")
      }
    }
  }

  /**
   * Research a single POI with semaphore permit management using MCP tools.
   * 
   * @param poi The point of interest to research
   * @param travelers List of travelers for context
   * @param clients Pre-configured LLM clients
   * @param mcpToolRegistry Registry for MCP tools
   * @param semaphore Semaphore for concurrency control
   * @return IO containing Either error or successful research result
   */
  private def researchPOIWithMCPTools(
    poi: PointOfInterest,
    travelers: List[Traveler],
    clients: ConfiguredClients,
    mcpToolRegistry: MCPToolRegistry,
    semaphore: cats.effect.std.Semaphore[IO],
    toolRateLimiters: Map[String, RateLimiter]
  ): IO[Either[String, ResearchedPointOfInterest]] = {
    // Acquire semaphore permit, execute research, then release permit automatically
    semaphore.permit.use { _ =>
      researchSinglePOIWithMCPTools(poi, travelers, clients, mcpToolRegistry, toolRateLimiters).attempt.map {
        case Right(result) => Right(result)
        case Left(error) => Left(s"Failed to research ${poi.name} with MCP tools: ${error.getMessage}")
      }
    }
  }

  /**
   * Research a single POI using the researcher LLM.
   * 
   * @param poi The point of interest to research
   * @param travelers List of travelers for context
   * @param clients Pre-configured LLM clients
   * @return IO containing either error message or researched POI
   */
  private def researchSinglePOI(
    poi: PointOfInterest,
    travelers: List[Traveler],
    clients: ConfiguredClients
  ): IO[ResearchedPointOfInterest] = {
    for {
      logger <- TripperLogger.forWorkflow[IO]
      _ <- logger.debug(s"Researching POI: ${poi.name}")
      
      prompt = POIResearchPrompt.buildPrompt(poi, travelers)
      _ <- logger.debug(s"Built research prompt for ${poi.name}")
      
      // Call researcher LLM with timeout
      result <- callResearcherLLM(prompt, clients).timeout(DEFAULT_RESEARCH_TIMEOUT)
      _ <- logger.debug(s"Received research response for ${poi.name}")
      
      // Parse structured output
      researchedPOI <- parseResearchResponse(result, poi)
      
      _ <- logger.debug(s"Successfully parsed research for ${poi.name}")
      
    } yield researchedPOI
  }.handleErrorWith { error =>
    TripperLogger.forWorkflow[IO].flatMap { logger =>
      logger.error(s"Research failed for ${poi.name}: ${error.getMessage}") *>
      IO.raiseError(new RuntimeException(s"Research failed for ${poi.name}: ${error.getMessage}"))
    }
  }

  /**
   * Research a single POI using the researcher LLM with MCP tools for enhanced research.
   * Uses conversational tool calling to access real-time data from web search, Wikipedia, etc.
   * 
   * @param poi The point of interest to research
   * @param travelers List of travelers for context
   * @param clients Pre-configured LLM clients
   * @param mcpToolRegistry Registry for MCP tools
   * @return IO containing either error message or researched POI
   */
  private def researchSinglePOIWithMCPTools(
    poi: PointOfInterest,
    travelers: List[Traveler],
    clients: ConfiguredClients,
    mcpToolRegistry: MCPToolRegistry,
    toolRateLimiters: Map[String, RateLimiter]
  ): IO[ResearchedPointOfInterest] = {
    for {
      logger <- TripperLogger.forWorkflow[IO]
      _ <- logger.debug(s"Researching POI with MCP tools: ${poi.name}")
      
      // Get MCP tools for CompletionOptions
      completionOptions <- mcpToolRegistry.getCompletionOptions
      _ <- logger.debug(s"Retrieved ${completionOptions.tools.length} MCP tools for research")
      
      // Build MCP-enhanced prompt
      prompt = POIResearchPrompt.buildMCPEnabledPrompt(poi, travelers)
      _ <- logger.debug(s"Built MCP-enabled research prompt for ${poi.name}")
      
      // Call researcher LLM with tools and timeout
      result <- callResearcherLLMWithTools(prompt, clients, completionOptions, mcpToolRegistry, toolRateLimiters).timeout(DEFAULT_RESEARCH_TIMEOUT)
      _ <- logger.debug(s"Received MCP-enhanced research response for ${poi.name}")
      
      // Parse structured output
      researchedPOI <- parseResearchResponse(result, poi)
      
      _ <- logger.debug(s"Successfully parsed MCP-enhanced research for ${poi.name}")
      
    } yield researchedPOI
  }.handleErrorWith { error =>
    TripperLogger.forWorkflow[IO].flatMap { logger =>
      logger.error(s"MCP-enhanced research failed for ${poi.name}: ${error.getMessage}") *>
      IO.raiseError(new RuntimeException(s"MCP-enhanced research failed for ${poi.name}: ${error.getMessage}"))
    }
  }

  /**
   * Call the researcher LLM with the research prompt.
   * 
   * @param prompt The research prompt
   * @param clients Pre-configured LLM clients
   * @return IO containing LLM response string
   */
  private def callResearcherLLM(prompt: String, clients: ConfiguredClients): IO[String] = {
    val userMessage = org.llm4s.llmconnect.model.UserMessage(prompt)
    val conversation = Conversation(List(
      org.llm4s.llmconnect.model.SystemMessage(POIResearchPrompt.getResearcherSystemMessage),
      userMessage
    ))
    
    IO.fromEither(
      clients.researcherClient.complete(conversation, clients.researcherOptions)
        .left.map(err => new RuntimeException(err.toString))
    ).map { completion =>
      // Extract the actual message content, not the Completion case class toString
      completion.message.content
    }
  }

  /**
   * Call the researcher LLM with the research prompt and MCP tools for enhanced research.
   * Uses conversational tool calling to handle tool requests and responses.
   * 
   * @param prompt The research prompt
   * @param clients Pre-configured LLM clients
   * @param completionOptions CompletionOptions with MCP tools included
   * @param mcpToolRegistry Registry for executing MCP tools
   * @return IO containing final LLM response string after tool calling
   */
  private def callResearcherLLMWithTools(
    prompt: String, 
    clients: ConfiguredClients, 
    completionOptions: CompletionOptions,
    mcpToolRegistry: MCPToolRegistry,
    toolRateLimiters: Map[String, RateLimiter]
  ): IO[String] = {
    // Create enhanced CompletionOptions with tools
    val enhancedOptions = clients.researcherOptions.copy(tools = completionOptions.tools)
    
    val userMessage = org.llm4s.llmconnect.model.UserMessage(prompt)
    val conversation = Conversation(List(
      org.llm4s.llmconnect.model.SystemMessage(POIResearchPrompt.getMCPEnabledResearcherSystemMessage),
      userMessage
    ))
    
    // Start conversational tool calling
    for {
      logger <- TripperLogger.forWorkflow[IO]
      _ <- logger.debug(s"Starting MCP tool-enabled research conversation")
      
      // Initial call with tools
      completion <- IO.fromEither(
        clients.researcherClient.complete(conversation, enhancedOptions)
          .left.map(err => new RuntimeException(err.toString))
      )
      
      // Handle tool calls if present
      finalResponse <- handleToolCalling(completion, prompt, clients, completionOptions, mcpToolRegistry, toolRateLimiters)
      
    } yield finalResponse
  }

  /**
   * Handle conversational tool calling for research.
   * Processes tool calls and continues conversation until final response.
   * 
   * @param completion Current LLM completion
   * @param prompt Original prompt for conversation context
   * @param clients Pre-configured LLM clients
   * @param completionOptions CompletionOptions with MCP tools
   * @param mcpToolRegistry Registry for executing MCP tools
   * @return IO containing final response string
   */
  private def handleToolCalling(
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
          println(s"Tool calling reached max iterations ($maxIterations), returning current response")
          currentCompletion.toString
        }
      } else {
        currentCompletion.message match {
          case assistantMsg: org.llm4s.llmconnect.model.AssistantMessage if assistantMsg.toolCalls.nonEmpty =>
            executeToolCalls(assistantMsg.toolCalls.toList, mcpToolRegistry, toolRateLimiters).flatMap { toolResults =>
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
                _ <- logger.debug(s"Continuing conversation with ${toolMessages.length} tool results")
                
                nextCompletion <- IO.fromEither(
                  clients.researcherClient.complete(
                    Conversation(updatedConversation),
                    clients.researcherOptions.copy(tools = completionOptions.tools)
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
      org.llm4s.llmconnect.model.SystemMessage(POIResearchPrompt.getMCPEnabledResearcherSystemMessage),
      org.llm4s.llmconnect.model.UserMessage(prompt)
    )
    
    iterate(completion, initialConversation, 0)
  }

  /**
   * Execute multiple tool calls via MCPToolRegistry.
   * 
   * @param toolCalls List of tool calls to execute
   * @param mcpToolRegistry Registry for executing tools
   * @return IO containing list of (toolCall, result) pairs
   */
  private def executeToolCalls(
    toolCalls: List[org.llm4s.llmconnect.model.ToolCall],
    mcpToolRegistry: MCPToolRegistry,
    toolRateLimiters: Map[String, RateLimiter]
  ): IO[List[(org.llm4s.llmconnect.model.ToolCall, String)]] = {
    
    def executeSingleToolCall(toolCall: org.llm4s.llmconnect.model.ToolCall): IO[(org.llm4s.llmconnect.model.ToolCall, String)] = {
      for {
        logger <- TripperLogger.forWorkflow[IO]
        _ <- logger.debug(s"Executing tool call: ${toolCall.name} with ID: ${toolCall.id}")
        
        // Get the tool from registry
        tools <- mcpToolRegistry.getTools
        toolOpt = tools.find(_.name == toolCall.name)
        
        result <- toolOpt match {
          case Some(toolFunction) =>
            // Execute the tool via the ToolFunction interface
            for {
              logger <- TripperLogger.forWorkflow[IO]
              _ <- logger.debug(s"Executing tool ${toolCall.name} with args: ${toolCall.arguments.render().take(200)}")
              _ <- toolRateLimiters.get(toolCall.name) match {
                case Some(rateLimiter) => rateLimiter.acquire
                case None => IO.unit
              }
              result <- IO.delay {
                try {
                  // Convert arguments to ujson.Value for tool execution
                  val argsJson = ujson.read(toolCall.arguments.render())
                  val rawResult = toolFunction.execute(argsJson)
                  
                  // Extract JSON content from MCP response format
                  val extractedResult = rawResult match {
                    case Right(result) =>
                      val rendered = result.render()
                      println(s"[DEBUG] Tool ${toolCall.name} raw result (first 500 chars): ${rendered.take(500)}")
                      try {
                        val resultJson = ujson.read(rendered)
                        // Check if this looks like an MCP response with content array
                        if (resultJson.obj.contains("content")) {
                          val content = resultJson("content").arr
                          if (content.nonEmpty && content(0).obj.get("type").map(_.str).contains("text")) {
                            content(0)("text").str
                          } else {
                            println(s"[DEBUG] Tool ${toolCall.name} content array structure: ${content.headOption.map(_.render().take(200)).getOrElse("empty")}")
                            rendered
                          }
                        } else {
                          // Result doesn't have content array, use as-is
                          println(s"[DEBUG] Tool ${toolCall.name} result has no 'content' key, using raw result")
                          rendered
                        }
                      } catch {
                        case ex: Exception => 
                          println(s"[DEBUG] Tool ${toolCall.name} failed to parse result as JSON: ${ex.getMessage}")
                          rendered
                      }
                    case Left(error) =>
                      println(s"[DEBUG] Tool ${toolCall.name} execution returned error: $error")
                      s"Tool execution failed: $error"
                  }
                  extractedResult
                } catch {
                  case ex: Exception =>
                    println(s"[DEBUG] Tool ${toolCall.name} threw exception: ${ex.getMessage}")
                    s"Tool execution error: ${ex.getMessage}"
                }
              }
              _ <- result match {
                case r if r.contains("failed") || r.contains("error") =>
                  logger.warn(s"Tool ${toolCall.name} execution failed: $result")
                case _ =>
                  logger.debug(s"Tool ${toolCall.name} executed successfully")
              }
            } yield result
          case None =>
            for {
              logger <- TripperLogger.forWorkflow[IO]
              _ <- logger.warn(s"Tool ${toolCall.name} not found in registry")
            } yield s"Tool '${toolCall.name}' not found"
        }
        
      } yield (toolCall, result)
    }.handleErrorWith { error =>
      TripperLogger.forWorkflow[IO].flatMap { logger =>
        logger.error(s"Failed to execute tool call: ${error.getMessage}") *>
        IO.pure((toolCall, s"Tool execution failed: ${error.getMessage}"))
      }
    }
    
    // Execute all tool calls in parallel
    toolCalls.parTraverse(executeSingleToolCall)
  }

  /**
   * Result of a tool call execution.
   */
  private case class ToolCallResult(toolCallId: String, content: String)

  /**
   * Parse structured output from LLM research response.
   * 
   * @param response The LLM response string
   * @param originalPOI The original POI being researched
   * @return IO containing parsed ResearchedPointOfInterest
   */
  private def parseResearchResponse(response: String, originalPOI: PointOfInterest): IO[ResearchedPointOfInterest] = {
    for {
      logger <- TripperLogger.forWorkflow[IO]
      _ <- logger.debug(s"Raw LLM response for ${originalPOI.name} (first 500 chars): ${response.take(500)}")
      
      // Extract JSON from response
      jsonContent = extractJsonFromResponse(response)
      _ <- logger.debug(s"Extracted JSON for ${originalPOI.name} (first 500 chars): ${jsonContent.take(500)}")
      
      // Parse the JSON as research response
      result <- IO.fromEither {
        decode[POIResearchResponse](jsonContent)
          .map(_.toResearchedPointOfInterest(originalPOI))
          .left.map { error =>
            new RuntimeException(
              s"Failed to parse research response: $error\n" +
              s"Raw response (first 200 chars): ${response.take(200)}\n" +
              s"Extracted JSON (first 200 chars): ${jsonContent.take(200)}"
            )
          }
      }
    } yield result
  }

  /**
   * Extract JSON content from LLM response.
   * Handles cases where LLM includes explanatory text around the JSON.
   * 
   * @param response The raw LLM response
   * @return Extracted JSON string
   */
  private def extractJsonFromResponse(response: String): String = {
    // Look for JSON object markers
    val objStart = response.indexOf('{')
    val objEnd = response.lastIndexOf('}')
    
    if (objStart >= 0 && objEnd > objStart) {
      response.substring(objStart, objEnd + 1)
    } else {
      response // Fallback to original response
    }
  }
}

/**
 * Intermediate case class for parsing LLM research response.
 * Matches the expected structured output format from the researcher LLM.
 */
final case class POIResearchResponse(
  research: String,
  links: List[LinkResponse],
  imageLinks: List[LinkResponse]
) {
  
  /**
   * Convert to domain ResearchedPointOfInterest.
   */
  def toResearchedPointOfInterest(originalPOI: PointOfInterest): ResearchedPointOfInterest = {
    ResearchedPointOfInterest(
      pointOfInterest = originalPOI,
      research = research,
      links = links.map(_.toInternetResource),
      imageLinks = imageLinks.map(_.toInternetResource)
    )
  }
}

/**
 * Intermediate case class for parsing link responses.
 */
final case class LinkResponse(
  url: String,
  title: Option[String],
  description: Option[String]
) {
  
  /**
   * Convert to domain InternetResource.
   */
  def toInternetResource: InternetResource = {
    InternetResource(
      url = url,
      title = title,
      description = description
    )
  }
}

object POIResearchResponse {
  
  /**
   * JSON decoder for POIResearchResponse.
   */
  implicit val decoder: Decoder[POIResearchResponse] = Decoder.forProduct3(
    "research", "links", "imageLinks"
  )(POIResearchResponse.apply)
}

object LinkResponse {
  
  /**
   * JSON decoder for LinkResponse.
   */
  implicit val decoder: Decoder[LinkResponse] = Decoder.forProduct3(
    "url", "title", "description"
  )(LinkResponse.apply)
}
