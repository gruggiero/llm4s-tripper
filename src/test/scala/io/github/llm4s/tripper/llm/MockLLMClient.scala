package io.github.llm4s.tripper.llm

import org.llm4s.llmconnect.model.{Completion, AssistantMessage, ToolCall, Conversation, StreamedChunk, CompletionOptions}
import org.llm4s.llmconnect.LLMClient
import org.llm4s.error.LLMError

/**
 * Mock LLM client for testing purposes.
 * Simulates LLM responses including tool calls for accommodation search.
 */
class MockLLMClient extends LLMClient {
  
  override def getContextWindow(): Int = 128000
  
  override def getReserveCompletion(): Int = 4000
  
  /**
    * Mock completion that simulates tool calling behavior.
    */
  override def complete(
    conversation: Conversation, 
    options: CompletionOptions
  ): Either[LLMError, Completion] = {
    
    // Check if tools are available and simulate tool calling
    if (options.tools.nonEmpty) {
      val toolCalls = options.tools.map { tool =>
        ToolCall(
          id = s"tool-call-${scala.util.Random.nextInt(1000)}",
          name = tool.name,
          arguments = extractToolArguments(tool.name)
        )
      }
      
      Right(Completion(
        id = "mock-completion-id",
        created = System.currentTimeMillis(),
        content = "I'll search for accommodations using the available tools.",
        model = "gpt-4",
        message = AssistantMessage(
          "I'll search for accommodations using the available tools.",
          toolCalls
        ),
        usage = None
      ))
    } else {
      // No tools available, return mock accommodation data
      val mockJson = """```json
[
  {
    "accommodationType": "Hotel",
    "name": "Mock Hotel",
    "bookingLink": "https://mock-booking.com/hotel/123",
    "priceRange": "$100-$150/night"
  }
]
```"""
      Right(Completion(
        id = "mock-completion-id",
        created = System.currentTimeMillis(),
        content = mockJson,
        model = "gpt-4",
        message = AssistantMessage(mockJson),
        usage = None
      ))
    }
  }
  
  /**
   * Mock streaming completion - not implemented for this test.
   */
  override def streamComplete(
    conversation: Conversation,
    options: CompletionOptions,
    onChunk: StreamedChunk => Unit
  ): Either[LLMError, Completion] = {
    complete(conversation, options)
  }
  
  /**
   * Extract tool arguments from the conversation for mock execution.
   */
  private def extractToolArguments(toolName: String): String = {
    // Generate mock arguments based on tool name
    toolName match {
      case "airbnb_search" =>
        """{"location": "Paris, France", "checkIn": "2024-06-15", "checkOut": "2024-06-18", "travelers": 2}"""
      case "booking_search" =>
        """{"location": "Paris, France", "checkIn": "2024-06-15", "checkOut": "2024-06-18", "travelers": 2}"""
      case "hotel_search" =>
        """{"location": "Paris, France", "checkIn": "2024-06-15", "checkOut": "2024-06-18", "travelers": 2}"""
      case _ => "{}"
    }
  }
}

object MockLLMClient {
  
  /**
   * Create a new mock LLM client instance.
   */
  def apply(): MockLLMClient = new MockLLMClient()
}
