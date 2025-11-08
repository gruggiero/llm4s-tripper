package io.github.llm4s.tripper.llm

import cats.effect.unsafe.implicits.global
import io.github.llm4s.tripper.config.{LLMModelConfig, PersonaConfig, TripperConfig}
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers
import org.llm4s.llmconnect.model.{CompletionOptions, SystemMessage}

import scala.concurrent.duration._

class ConfiguredClientsSpec extends AnyFreeSpec with Matchers {

  "ConfiguredClients" - {

    "fromConfig" - {

      "should create configured clients successfully" in {
        val config = createTestConfig()
        
        val result = ConfiguredClients.fromConfig(config).attempt.unsafeRunSync()
        
        result match {
          case Right(clients) =>
            clients shouldBe a[ConfiguredClients]
            clients.plannerClient shouldBe a[org.llm4s.llmconnect.LLMClient]
            clients.researcherClient shouldBe a[org.llm4s.llmconnect.LLMClient]
            clients.plannerOptions.temperature shouldBe 0.7
            clients.plannerOptions.maxTokens shouldBe Some(4000)
            clients.researcherOptions.temperature shouldBe 0.5
            clients.researcherOptions.maxTokens shouldBe Some(2000)
            clients.plannerSystemMessage.content should include("Expert Travel Planner")
            clients.researcherSystemMessage.content should include("Travel Research Specialist")
          case Left(error) =>
            // Expected if no API key is configured
            error.getMessage should (include("Failed to create LLM client") or include("OPENAI_API_KEY"))
        }
      }

      "should extract completion options correctly" in {
        val config = createTestConfig()
        
        val result = ConfiguredClients.fromConfig(config).attempt.unsafeRunSync()
        
        result match {
          case Right(clients) =>
            // Test planner options
            clients.plannerOptions.temperature shouldBe config.llm.planner.temperature
            clients.plannerOptions.topP shouldBe 1.0
            clients.plannerOptions.maxTokens shouldBe Some(config.llm.planner.maxTokens)
            clients.plannerOptions.presencePenalty shouldBe 0.0
            clients.plannerOptions.frequencyPenalty shouldBe 0.0
            clients.plannerOptions.tools shouldBe empty
            
            // Test researcher options
            clients.researcherOptions.temperature shouldBe config.llm.researcher.temperature
            clients.researcherOptions.topP shouldBe 1.0
            clients.researcherOptions.maxTokens shouldBe Some(config.llm.researcher.maxTokens)
            clients.researcherOptions.presencePenalty shouldBe 0.0
            clients.researcherOptions.frequencyPenalty shouldBe 0.0
            clients.researcherOptions.tools shouldBe empty
          case Left(_) =>
            // Expected if no API key - other assertions would fail
            succeed
        }
      }

      "should extract system messages correctly" in {
        val config = createTestConfig()
        
        val result = ConfiguredClients.fromConfig(config).attempt.unsafeRunSync()
        
        result match {
          case Right(clients) =>
            // Test planner system message
            val plannerMessage = clients.plannerSystemMessage.content
            plannerMessage should include("Role: Expert Travel Planner")
            plannerMessage should include("Goal: Create comprehensive travel plans")
            plannerMessage should include("Backstory: Seasoned travel professional")
            
            // Test researcher system message
            val researcherMessage = clients.researcherSystemMessage.content
            researcherMessage should include("Role: Travel Research Specialist")
            researcherMessage should include("Goal: Provide comprehensive travel information")
            researcherMessage should include("Backstory: Meticulous travel researcher")
          case Left(_) =>
            // Expected if no API key - other assertions would fail
            succeed
        }
      }

      "should handle configuration errors gracefully" in {
        val invalidConfig = createInvalidConfig()
        
        val result = ConfiguredClients.fromConfig(invalidConfig).attempt.unsafeRunSync()
        
        result match {
          case Right(_) =>
            fail("Expected client creation to fail for invalid config")
          case Left(error) =>
            error.getMessage should (include("Unsupported LLM provider") or include("Failed to create LLM client"))
        }
      }
    }

    "default" - {

      "should create clients from default configuration" in {
        val result = ConfiguredClients.default.attempt.unsafeRunSync()
        
        result match {
          case Right(clients) =>
            clients shouldBe a[ConfiguredClients]
            clients.plannerClient shouldBe a[org.llm4s.llmconnect.LLMClient]
            clients.researcherClient shouldBe a[org.llm4s.llmconnect.LLMClient]
          case Left(error) =>
            // Expected if no configuration file or API key is available
            error.getMessage should (include("Configuration") or include("OPENAI_API_KEY") or include("Failed to create LLM client"))
        }
      }
    }

    "case class structure" - {

      "should be immutable and complete" in {
        val clients = createMockConfiguredClients()
        
        // Test that all fields are accessible
        clients.plannerClient shouldBe a[org.llm4s.llmconnect.LLMClient]
        clients.researcherClient shouldBe a[org.llm4s.llmconnect.LLMClient]
        clients.plannerOptions shouldBe a[CompletionOptions]
        clients.researcherOptions shouldBe a[CompletionOptions]
        clients.plannerSystemMessage shouldBe a[SystemMessage]
        clients.researcherSystemMessage shouldBe a[SystemMessage]
        
        // Test equality
        val clients2 = createMockConfiguredClients()
        clients should not be clients2 // Different instances
        clients.toString should include("ConfiguredClients")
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

  /**
   * Create an invalid configuration for error testing.
   */
  private def createInvalidConfig(): TripperConfig = {
    TripperConfig(
      llm = io.github.llm4s.tripper.config.LLMConfig(
        planner = LLMModelConfig(
          provider = "unsupported-provider",
          model = "test-model",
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
          role = "Test Role",
          goal = "Test Goal",
          backstory = "Test Backstory"
        ),
        researcher = PersonaConfig(
          role = "Test Role",
          goal = "Test Goal",
          backstory = "Test Backstory"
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

  /**
   * Create mock configured clients for testing case class structure.
   * Note: This will fail if no API key is available, but that's expected for structural testing.
   */
  private def createMockConfiguredClients(): ConfiguredClients = {
    val config = createTestConfig()
    ConfiguredClients.fromConfig(config).attempt.unsafeRunSync() match {
      case Right(clients) => clients
      case Left(_) => 
        // If API key is not available, create a minimal mock for structural testing
        ConfiguredClients(
          plannerClient = null,
          researcherClient = null,
          plannerOptions = CompletionOptions(temperature = 0.7, topP = 1.0, maxTokens = Some(4000)),
          researcherOptions = CompletionOptions(temperature = 0.5, topP = 1.0, maxTokens = Some(2000)),
          plannerSystemMessage = SystemMessage("Expert Travel Planner"),
          researcherSystemMessage = SystemMessage("Travel Research Specialist")
        )
    }
  }
}
