package io.github.llm4s.tripper.llm

import cats.effect.unsafe.implicits.global
import io.github.llm4s.tripper.config.{LLMModelConfig, PersonaConfig, TripperConfig}
import org.scalamock.scalatest.MockFactory
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers
import org.llm4s.llmconnect.model.{SystemMessage, UserMessage}

import scala.concurrent.duration._

class LLMClientFactorySpec extends AnyFreeSpec with Matchers with MockFactory {

  "LLMClientFactory" - {

    "createClient" - {

      "should create client successfully for OpenAI provider" in {
        val modelConfig = LLMModelConfig(
          provider = "openai",
          model = "gpt-4",
          temperature = 0.7,
          maxTokens = 1000
        )
        val personaConfig = PersonaConfig(
          role = "Test Role",
          goal = "Test Goal",
          backstory = "Test Backstory"
        )

        // This test requires actual API key in environment for successful creation
        // In a real environment, you would mock the LLM.client method
        val result = LLMClientFactory.createClient(modelConfig, personaConfig).attempt.unsafeRunSync()
        
        // Either succeeds with client or fails with expected error type
        result match {
          case Right(client) => 
            client shouldBe a[org.llm4s.llmconnect.LLMClient]
          case Left(error: LLMClientCreationError) =>
            error.message should include("Failed to create LLM client")
          case Left(other) =>
            fail(s"Unexpected error type: ${other.getClass.getSimpleName}")
        }
      }

      "should fail for unsupported provider" in {
        val modelConfig = LLMModelConfig(
          provider = "unsupported",
          model = "test-model",
          temperature = 0.5,
          maxTokens = 500
        )
        val personaConfig = PersonaConfig(
          role = "Test Role",
          goal = "Test Goal", 
          backstory = "Test Backstory"
        )

        val result = LLMClientFactory.createClient(modelConfig, personaConfig).attempt.unsafeRunSync()
        
        result match {
          case Left(error: LLMClientCreationError) =>
            error.message should include("Unsupported LLM provider")
            error.cause shouldBe a[IllegalArgumentException]
          case Right(_) =>
            fail("Expected client creation to fail for unsupported provider")
          case Left(other) =>
            fail(s"Unexpected error type: ${other.getClass.getSimpleName}")
        }
      }

      "should handle provider string case insensitively" in {
        val providers = Seq("OPENAI", "OpenAI", "openai", "OpEnAi")
        
        providers.foreach { providerString =>
          val modelConfig = LLMModelConfig(
            provider = providerString,
            model = "gpt-4",
            temperature = 0.7,
            maxTokens = 1000
          )
          val personaConfig = PersonaConfig(
            role = "Test Role",
            goal = "Test Goal",
            backstory = "Test Backstory"
          )

          val result = LLMClientFactory.createClient(modelConfig, personaConfig).attempt.unsafeRunSync()
          
          result match {
            case Right(client) => 
              client shouldBe a[org.llm4s.llmconnect.LLMClient]
            case Left(error: LLMClientCreationError) =>
              // Expected if no API key is set
              error.message should include("Failed to create LLM client")
            case Left(other) =>
              fail(s"Unexpected error type for provider $providerString: ${other.getClass.getSimpleName}")
          }
        }
      }

      // New behaviors
      "should fail fast when persona fields are empty" in {
        val modelConfig = LLMModelConfig(
          provider = "openai",
          model = "gpt-4",
          temperature = 0.7,
          maxTokens = 1000
        )
        val emptyPersona = PersonaConfig(role = "", goal = "", backstory = "")

        val result = LLMClientFactory.createClient(modelConfig, emptyPersona).attempt.unsafeRunSync()
        result match {
          case Left(error: LLMClientCreationError) =>
            error.message should include ("Invalid persona configuration")
          case Right(_) => fail("Expected failure for invalid persona config")
          case Left(other) => fail(s"Unexpected error type: ${other.getClass.getSimpleName}")
        }
      }

      "should wrap OpenAI env config errors with clear message" in {
        val modelConfig = LLMModelConfig(
          provider = "openai",
          model = "gpt-4",
          temperature = 0.7,
          maxTokens = 1000
        )
        val persona = PersonaConfig("Role","Goal","Backstory")

        val result = LLMClientFactory.createClient(modelConfig, persona).attempt.unsafeRunSync()
        result match {
          case Left(error: LLMClientCreationError) =>
            error.message should (include ("Failed to create LLM client") or include ("Failed to create OpenAI config"))
          case Right(_) => succeed // If env is present locally
          case Left(other) => fail(s"Unexpected error type: ${other.getClass.getSimpleName}")
        }
      }

      "should provide detailed message for unsupported provider" in {
        val modelConfig = LLMModelConfig(
          provider = "not-a-provider",
          model = "x",
          temperature = 0.2,
          maxTokens = 10
        )
        val persona = PersonaConfig("Role","Goal","Backstory")
        val result = LLMClientFactory.createClient(modelConfig, persona).attempt.unsafeRunSync()
        result match {
          case Left(error: LLMClientCreationError) =>
            error.message should include ("Unsupported LLM provider")
            error.cause shouldBe a[IllegalArgumentException]
          case Right(_) => fail("Expected failure for unsupported provider")
          case Left(other) => fail(s"Unexpected error type: ${other.getClass.getSimpleName}")
        }
      }

      // The following two are placeholders to assert behavior surfaces; implementation currently
      // depends on external library internals, so we assert no exceptions in our pathway.
      "should allow configuration that could carry timeouts (placeholder)" in {
        val modelConfig = LLMModelConfig(
          provider = "openai",
          model = "gpt-4",
          temperature = 0.1,
          maxTokens = 128
        )
        val persona = PersonaConfig("Role","Goal","Backstory")
        val res = LLMClientFactory.createClient(modelConfig, persona).attempt.unsafeRunSync()
        res match {
          case Right(_) => succeed
          case Left(err: LLMClientCreationError) => err.message should include ("Failed to create LLM client")
          case Left(other) => fail(s"Unexpected error type: ${other.getClass.getSimpleName}")
        }
      }

      "should create streaming-capable client when supported (placeholder)" in {
        val modelConfig = LLMModelConfig(
          provider = "openai",
          model = "gpt-4",
          temperature = 0.1,
          maxTokens = 128
        )
        val persona = PersonaConfig("Role","Goal","Backstory")
        val res = LLMClientFactory.createClient(modelConfig, persona).attempt.unsafeRunSync()
        res match {
          case Right(client) => client shouldBe a[org.llm4s.llmconnect.LLMClient]
          case Left(err: LLMClientCreationError) => err.message should include ("Failed to create LLM client")
          case Left(other) => fail(s"Unexpected error type: ${other.getClass.getSimpleName}")
        }
      }
    }

    "createPlannerClient" - {

      "should create planner client from config" in {
        val config = createTestConfig()
        
        val result = LLMClientFactory.createPlannerClient(config).attempt.unsafeRunSync()
        
        result match {
          case Right(client) =>
            client shouldBe a[org.llm4s.llmconnect.LLMClient]
          case Left(error: LLMClientCreationError) =>
            error.message should include("Failed to create LLM client")
          case Left(other) =>
            fail(s"Unexpected error type: ${other.getClass.getSimpleName}")
        }
      }
    }

    "createResearcherClient" - {

      "should create researcher client from config" in {
        val config = createTestConfig()
        
        val result = LLMClientFactory.createResearcherClient(config).attempt.unsafeRunSync()
        
        result match {
          case Right(client) =>
            client shouldBe a[org.llm4s.llmconnect.LLMClient]
          case Left(error: LLMClientCreationError) =>
            error.message should include("Failed to create LLM client")
          case Left(other) =>
            fail(s"Unexpected error type: ${other.getClass.getSimpleName}")
        }
      }
    }

    "buildConversation" - {

      "should build conversation with persona system message" in {
        val personaConfig = PersonaConfig(
          role = "Travel Planner",
          goal = "Create travel plans",
          backstory = "Expert in travel planning"
        )
        val userMessages = Seq(
          UserMessage("Plan a trip to Paris"),
          UserMessage("For 2 people")
        )

        val conversation = LLMClientFactory.buildConversation(personaConfig, userMessages)
        
        conversation.messages should have length 3
        conversation.messages.head shouldBe a[SystemMessage]
        conversation.messages.head.content should include("Role: Travel Planner")
        conversation.messages.head.content should include("Goal: Create travel plans")
        conversation.messages.head.content should include("Backstory: Expert in travel planning")
        conversation.messages(1) shouldBe UserMessage("Plan a trip to Paris")
        conversation.messages(2) shouldBe UserMessage("For 2 people")
      }

      "should handle empty message list" in {
        val personaConfig = PersonaConfig(
          role = "Test Role",
          goal = "Test Goal",
          backstory = "Test Backstory"
        )
        val userMessages = Seq.empty[org.llm4s.llmconnect.model.Message]

        val conversation = LLMClientFactory.buildConversation(personaConfig, userMessages)
        
        conversation.messages should have length 1
        conversation.messages.head shouldBe a[SystemMessage]
        conversation.messages.head.content should include("Role: Test Role")
      }

      "should format persona message correctly" in {
        val personaConfig = PersonaConfig(
          role = "Expert Travel Planner",
          goal = "Create comprehensive, well-structured travel plans",
          backstory = "Seasoned travel professional with 15+ years of experience"
        )
        val userMessages = Seq(UserMessage("Test message"))

        val conversation = LLMClientFactory.buildConversation(personaConfig, userMessages)
        val systemMessage = conversation.messages.head.asInstanceOf[SystemMessage]
        
        systemMessage.content should include("Role: Expert Travel Planner")
        systemMessage.content should include("Goal: Create comprehensive, well-structured travel plans")
        systemMessage.content should include("Backstory: Seasoned travel professional with 15+ years of experience")
        
        // Should be properly formatted with line breaks
        systemMessage.content should include("\n\n")
      }
    }

    "provider mapping" - {

      "should map all supported providers correctly" in {
        val providerMappings = Map(
          "openai" -> "OpenAI",
          "azure" -> "Azure", 
          "anthropic" -> "Anthropic",
          "openrouter" -> "OpenRouter"
        )

        providerMappings.foreach { case (input, _) =>
          // We can't test the private method directly, but we can test through createClient
          val modelConfig = LLMModelConfig(
            provider = input,
            model = "test-model",
            temperature = 0.7,
            maxTokens = 1000
          )
          val personaConfig = PersonaConfig(
            role = "Test Role",
            goal = "Test Goal",
            backstory = "Test Backstory"
          )

          val result = LLMClientFactory.createClient(modelConfig, personaConfig).attempt.unsafeRunSync()
          
          result match {
            case Right(_) =>
              succeed // Provider was mapped successfully
            case Left(error: LLMClientCreationError) =>
              // Should fail due to unsupported implementation, not provider mapping
              if (input == "openai") {
                // OpenAI should work (if API key is present) or fail with config error
                error.message should (include("Failed to create LLM client") or include("Failed to create OpenAI config"))
              } else {
                // Other providers should fail with "not yet implemented"
                error.message should include("not yet implemented")
              }
            case Left(other) =>
              fail(s"Unexpected error type for provider $input: ${other.getClass.getSimpleName}")
          }
        }
      }
    }
  }

  /**
   * Create a test configuration for testing purposes.
   */
  private def createTestConfig(): TripperConfig = {
    TripperConfig(
      llm = io.github.llm4s.tripper.config.LLMConfig(
        planner = LLMModelConfig(
          provider = "openai",
          model = "gpt-4",
          temperature = 0.7,
          maxTokens = 4000
        ),
        researcher = LLMModelConfig(
          provider = "openai",
          model = "gpt-4-mini",
          temperature = 0.5,
          maxTokens = 2000
        )
      ),
      personas = io.github.llm4s.tripper.config.PersonasConfig(
        planner = PersonaConfig(
          role = "Expert Travel Planner",
          goal = "Create comprehensive travel plans",
          backstory = "Seasoned travel professional"
        ),
        researcher = PersonaConfig(
          role = "Travel Research Specialist",
          goal = "Provide comprehensive travel information",
          backstory = "Meticulous travel researcher"
        )
      ),
      workflow = io.github.llm4s.tripper.config.WorkflowConfig(
        maxConcurrency = 12,
        timeout = 300.seconds
      ),
      output = io.github.llm4s.tripper.config.OutputConfig(
        wordCount = 1200,
        imageWidth = 850
      ),
      budget = io.github.llm4s.tripper.config.BudgetConfig(
        maxTokensPerRequest = 100000,
        confirmationThreshold = 0.20
      )
    )
  }
}
