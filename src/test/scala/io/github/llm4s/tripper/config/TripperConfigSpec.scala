package io.github.llm4s.tripper.config

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers
import org.llm4s.llmconnect.model.MessageRole
import scala.concurrent.duration.*

class TripperConfigSpec extends AnyFreeSpec with Matchers {

  "LLMModelConfig" - {

    "convert to CompletionOptions correctly" in {
      val config = LLMModelConfig(
        provider = "openai",
        model = "gpt-4",
        temperature = 0.7,
        maxTokens = 4000
      )

      val options = config.toCompletionOptions

      options.temperature shouldBe 0.7
      options.topP shouldBe 1.0
      options.maxTokens shouldBe Some(4000)
      options.presencePenalty shouldBe 0.0
      options.frequencyPenalty shouldBe 0.0
      options.tools shouldBe Seq.empty
    }

    "convert to LLM model environment string correctly" in {
      val config = LLMModelConfig(
        provider = "openai",
        model = "gpt-4",
        temperature = 0.7,
        maxTokens = 4000
      )

      val envString = config.toLLMModelEnv
      envString shouldBe "openai/gpt-4"
    }

    "handle different providers correctly" in {
      val anthropicConfig = LLMModelConfig(
        provider = "anthropic",
        model = "claude-3-sonnet",
        temperature = 0.5,
        maxTokens = 3000
      )

      val envString = anthropicConfig.toLLMModelEnv
      envString shouldBe "anthropic/claude-3-sonnet"
    }

    "convert zero maxTokens correctly" in {
      val config = LLMModelConfig(
        provider = "openai",
        model = "gpt-4",
        temperature = 0.7,
        maxTokens = 0
      )

      val options = config.toCompletionOptions
      options.maxTokens shouldBe Some(0)
    }
  }

  "PersonaConfig" - {

    "convert to SystemMessage correctly" in {
      val config = PersonaConfig(
        role = "Expert Travel Planner",
        goal = "Create comprehensive travel plans",
        backstory = "15+ years of experience in travel planning"
      )

      val systemMessage = config.toSystemMessage

      systemMessage.role shouldBe MessageRole.System
      systemMessage.content should include("Role: Expert Travel Planner")
      systemMessage.content should include("Goal: Create comprehensive travel plans")
      systemMessage.content should include("Backstory: 15+ years of experience in travel planning")
    }

    "handle multiline content correctly" in {
      val config = PersonaConfig(
        role = "Multi-line\nRole",
        goal = "Multi-line\nGoal",
        backstory = "Multi-line\nBackstory"
      )

      val systemMessage = config.toSystemMessage

      systemMessage.content should include("Role: Multi-line\nRole")
      systemMessage.content should include("Goal: Multi-line\nGoal")
      systemMessage.content should include("Backstory: Multi-line\nBackstory")
    }

    "handle empty fields gracefully" in {
      val config = PersonaConfig(
        role = "",
        goal = "",
        backstory = ""
      )

      val systemMessage = config.toSystemMessage

      systemMessage.content should include("Role: ")
      systemMessage.content should include("Goal: ")
      systemMessage.content should include("Backstory: ")
    }

    "handle special characters correctly" in {
      val config = PersonaConfig(
        role = "Travel Planner & Guide",
        goal = "Create plans with \"quotes\" and 'apostrophes'",
        backstory = "Works with $100 budgets & 50+ destinations"
      )

      val systemMessage = config.toSystemMessage

      systemMessage.content should include("Travel Planner & Guide")
      systemMessage.content should include("Create plans with \"quotes\" and 'apostrophes'")
      systemMessage.content should include("$100 budgets & 50+ destinations")
    }
  }

  "Conversion integration" - {

    "create complete workflow configuration" in {
      val tripperConfig = TripperConfig(
        llm = LLMConfig(
          planner = LLMModelConfig("openai", "gpt-4", 0.7, 4000),
          researcher = LLMModelConfig("openai", "gpt-4-mini", 0.5, 2000)
        ),
        personas = PersonasConfig(
          planner = PersonaConfig(
            role = "Expert Travel Planner",
            goal = "Create comprehensive travel plans",
            backstory = "15+ years of experience"
          ),
          researcher = PersonaConfig(
            role = "Travel Research Specialist",
            goal = "Research locations thoroughly",
            backstory = "Expert in travel research"
          )
        ),
        workflow = WorkflowConfig(maxConcurrency = 12, timeout = 300.seconds),
        output = OutputConfig(wordCount = 1200, imageWidth = 850),
        budget = BudgetConfig(maxTokensPerRequest = 100000, confirmationThreshold = 0.20)
      )

      // Test planner conversion
      val plannerOptions = tripperConfig.llm.planner.toCompletionOptions
      plannerOptions.temperature shouldBe 0.7
      plannerOptions.maxTokens shouldBe Some(4000)

      val plannerEnv = tripperConfig.llm.planner.toLLMModelEnv
      plannerEnv shouldBe "openai/gpt-4"

      val plannerSystemMessage = tripperConfig.personas.planner.toSystemMessage
      plannerSystemMessage.content should include("Expert Travel Planner")

      // Test researcher conversion
      val researcherOptions = tripperConfig.llm.researcher.toCompletionOptions
      researcherOptions.temperature shouldBe 0.5
      researcherOptions.maxTokens shouldBe Some(2000)

      val researcherEnv = tripperConfig.llm.researcher.toLLMModelEnv
      researcherEnv shouldBe "openai/gpt-4-mini"

      val researcherSystemMessage = tripperConfig.personas.researcher.toSystemMessage
      researcherSystemMessage.content should include("Travel Research Specialist")
    }

    "maintain consistency across multiple conversions" in {
      val config = LLMModelConfig("openai", "gpt-4", 0.7, 4000)

      // Convert multiple times to ensure consistency
      val options1 = config.toCompletionOptions
      val options2 = config.toCompletionOptions
      val env1 = config.toLLMModelEnv
      val env2 = config.toLLMModelEnv

      options1 shouldBe options2
      env1 shouldBe env2
    }
  }
}
