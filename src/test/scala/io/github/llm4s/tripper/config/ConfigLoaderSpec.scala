package io.github.llm4s.tripper.config

import com.typesafe.config.ConfigFactory
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers

import scala.concurrent.duration.*
import pureconfig.error.*

class ConfigLoaderSpec extends AnyFreeSpec with Matchers {

  "ConfigLoader" - {

    "load valid configuration" in {
      val configString = """
        tripper {
          llm {
            planner {
              provider = "openai"
              model = "gpt-4"
              temperature = 0.7
              max-tokens = 4000
              timeout = 60s
            }
            researcher {
              provider = "openai"
              model = "gpt-4-mini"
              temperature = 0.5
              max-tokens = 2000
              timeout = 30s
            }
          }
          personas {
            planner {
              role = "Travel Planner"
              goal = "Create travel plans"
              backstory = "Expert planner"
            }
            researcher {
              role = "Researcher"
              goal = "Research locations"
              backstory = "Expert researcher"
            }
          }
          workflow {
            max-concurrency = 12
            timeout = 300s
          }
          output {
            word-count = 1200
            image-width = 850
          }
          budget {
            max-tokens-per-request = 100000
            confirmation-threshold = 0.20
          }
        }
        mcp {
          timeout = 30s
          enabled-servers = "google-maps,brave-search,wikipedia,airbnb"
        }
        api-keys {
          google-maps = "test-google-key"
          brave-search = "test-brave-key"
          github = "test-github-key"
        }
      """
      
      val config = ConfigFactory.parseString(configString)
      val result = ConfigLoader.loadFromConfig(config)
      
      result.llm.planner.provider shouldBe "openai"
      result.llm.planner.model shouldBe "gpt-4"
      result.llm.planner.temperature shouldBe 0.7
      result.llm.planner.maxTokens shouldBe 4000
      
      result.personas.planner.role shouldBe "Travel Planner"
      result.personas.planner.goal shouldBe "Create travel plans"
      result.personas.planner.backstory shouldBe "Expert planner"
      
      result.workflow.maxConcurrency shouldBe 12
      result.workflow.timeout shouldBe 300.seconds
      
      result.output.wordCount shouldBe 1200
      result.output.imageWidth shouldBe 850
      
      result.budget.maxTokensPerRequest shouldBe 100000
      result.budget.confirmationThreshold shouldBe 0.20
      
      // Test separate MCP configuration loading
      val mcpConfig = ConfigLoader.loadMCPFromConfig(config)
      mcpConfig.timeout shouldBe 30.seconds
      mcpConfig.enabledServers shouldBe "google-maps,brave-search,wikipedia,airbnb"
      
      // Test separate API keys configuration loading
      val apiKeysConfig = ConfigLoader.loadAPIKeysFromConfig(config)
      apiKeysConfig.googleMaps shouldBe Some("test-google-key")
      apiKeysConfig.braveSearch shouldBe Some("test-brave-key")
      apiKeysConfig.github shouldBe Some("test-github-key")
    }

    "fail on missing required fields" in {
      val configString = """
        tripper {
          llm {
            planner {
              provider = "openai"
              # missing model
              temperature = 0.7
              max-tokens = 4000
            }
          }
        }
      """
      
      val config = ConfigFactory.parseString(configString)
      assertThrows[ConfigReaderException[?]] {
        ConfigLoader.loadFromConfig(config)
      }
    }

    "fail on invalid temperature values" in {
      val configString = """
        tripper {
          llm {
            planner {
              provider = "openai"
              model = "gpt-4"
              temperature = 3.0  # invalid, must be <= 2.0
              max-tokens = 4000
              timeout = 60s
            }
            researcher {
              provider = "openai"
              model = "gpt-4-mini"
              temperature = -1.0  # invalid, must be >= 0.0
              max-tokens = 2000
              timeout = 30s
            }
          }
          personas {
            planner {
              role = "Travel Planner"
              goal = "Create travel plans"
              backstory = "Expert planner"
            }
            researcher {
              role = "Researcher"
              goal = "Research locations"
              backstory = "Expert researcher"
            }
          }
          workflow {
            max-concurrency = 12
            timeout = 300s
          }
          output {
            word-count = 1200
            image-width = 850
          }
          budget {
            max-tokens-per-request = 100000
            confirmation-threshold = 0.20
          }
        }
      """
      
      val config = ConfigFactory.parseString(configString)
      assertThrows[IllegalArgumentException] {
        ConfigLoader.loadFromConfig(config)
      }
    }

    "fail on empty persona fields" in {
      val configString = """
        tripper {
          llm {
            planner {
              provider = "openai"
              model = "gpt-4"
              temperature = 0.7
              max-tokens = 4000
              timeout = 60s
            }
            researcher {
              provider = "openai"
              model = "gpt-4-mini"
              temperature = 0.5
              max-tokens = 2000
              timeout = 30s
            }
          }
          personas {
            planner {
              role = ""  # invalid, cannot be empty
              goal = "Create travel plans"
              backstory = "Expert planner"
            }
            researcher {
              role = "Researcher"
              goal = ""  # invalid, cannot be empty
              backstory = "Expert researcher"
            }
          }
          workflow {
            max-concurrency = 12
            timeout = 300s
          }
          output {
            word-count = 1200
            image-width = 850
          }
          budget {
            max-tokens-per-request = 100000
            confirmation-threshold = 0.20
          }
        }
      """
      
      val config = ConfigFactory.parseString(configString)
      assertThrows[IllegalArgumentException] {
        ConfigLoader.loadFromConfig(config)
      }
    }

    "fail on invalid workflow configuration" in {
      val configString = """
        tripper {
          llm {
            planner {
              provider = "openai"
              model = "gpt-4"
              temperature = 0.7
              max-tokens = 4000
              timeout = 60s
            }
            researcher {
              provider = "openai"
              model = "gpt-4-mini"
              temperature = 0.5
              max-tokens = 2000
              timeout = 30s
            }
          }
          personas {
            planner {
              role = "Travel Planner"
              goal = "Create travel plans"
              backstory = "Expert planner"
            }
            researcher {
              role = "Researcher"
              goal = "Research locations"
              backstory = "Expert researcher"
            }
          }
          workflow {
            max-concurrency = 0  # invalid, must be positive
            timeout = 300s
          }
          output {
            word-count = 1200
            image-width = 850
          }
          budget {
            max-tokens-per-request = 100000
            confirmation-threshold = 0.20
          }
        }
      """
      
      val config = ConfigFactory.parseString(configString)
      assertThrows[IllegalArgumentException] {
        ConfigLoader.loadFromConfig(config)
      }
    }

    "handle environment variable overrides" in {
      val configString = """
        tripper {
          llm {
            planner {
              provider = "openai"
              model = "gpt-4"
              temperature = 0.7
              max-tokens = 4000
              timeout = 60s
            }
            researcher {
              provider = "openai"
              model = "gpt-4-mini"
              temperature = 0.5
              max-tokens = 2000
              timeout = 30s
            }
          }
          personas {
            planner {
              role = "Travel Planner"
              goal = "Create travel plans"
              backstory = "Expert planner"
            }
            researcher {
              role = "Researcher"
              goal = "Research locations"
              backstory = "Expert researcher"
            }
          }
          workflow {
            max-concurrency = 12
            timeout = 300s
          }
          output {
            word-count = 1200
            image-width = 850
          }
          budget {
            max-tokens-per-request = 100000
            confirmation-threshold = 0.20
          }
        }
        mcp {
          timeout = 30s
          enabled-servers = "google-maps,brave-search,wikipedia,airbnb"
        }
        api-keys {
          google-maps = "default-key"
          brave-search = "default-key"
          github = "default-key"
        }
      """
      
      // Set environment variable
      System.setProperty("mcp.enabled-servers", "wikipedia,fetch")
      
      try {
        // Invalidate caches to ensure fresh system properties
        ConfigFactory.invalidateCaches()
        val config = ConfigFactory.systemProperties().withFallback(ConfigFactory.parseString(configString))
        val result = ConfigLoader.loadMCPFromConfig(config)
        
        result.enabledServers shouldBe "wikipedia,fetch"
      } finally {
        System.clearProperty("mcp.enabled-servers")
      }
    }

    "load configuration with missing API keys" in {
      val configString = """
        tripper {
          llm {
            planner {
              provider = "openai"
              model = "gpt-4"
              temperature = 0.7
              max-tokens = 4000
              timeout = 60s
            }
            researcher {
              provider = "openai"
              model = "gpt-4-mini"
              temperature = 0.5
              max-tokens = 2000
              timeout = 30s
            }
          }
          personas {
            planner {
              role = "Travel Planner"
              goal = "Create travel plans"
              backstory = "Expert planner"
            }
            researcher {
              role = "Researcher"
              goal = "Research locations"
              backstory = "Expert researcher"
            }
          }
          workflow {
            max-concurrency = 12
            timeout = 300s
          }
          output {
            word-count = 1200
            image-width = 850
          }
          budget {
            max-tokens-per-request = 100000
            confirmation-threshold = 0.20
          }
        }
        mcp {
          timeout = 30s
          enabled-servers = "google-maps,brave-search,wikipedia,airbnb"
        }
        api-keys {
          google-maps = "test-google-key"
          # brave-search missing
          # github missing
        }
      """
      
      val config = ConfigFactory.parseString(configString)
      val result = ConfigLoader.loadAPIKeysFromConfig(config)
      
      result.googleMaps shouldBe Some("test-google-key")
      result.braveSearch shouldBe None
      result.github shouldBe None
    }

    "fail on invalid MCP timeout" in {
      val configString = """
        mcp {
          timeout = 0s  # invalid, must be positive
          enabled-servers = "google-maps,brave-search,wikipedia,airbnb"
        }
      """
      
      val config = ConfigFactory.parseString(configString)
      assertThrows[IllegalArgumentException] {
        ConfigLoader.loadMCPFromConfig(config)
      }
    }

    "fail on empty enabled servers" in {
      val configString = """
        mcp {
          timeout = 30s
          enabled-servers = ""  # invalid, cannot be empty
        }
      """
      
      val config = ConfigFactory.parseString(configString)
      assertThrows[IllegalArgumentException] {
        ConfigLoader.loadMCPFromConfig(config)
      }
    }

    "fail on invalid server names in enabled servers" in {
      val configString = """
        mcp {
          timeout = 30s
          enabled-servers = "google-maps,invalid-server,wikipedia"
        }
      """
      
      val config = ConfigFactory.parseString(configString)
      assertThrows[IllegalArgumentException] {
        ConfigLoader.loadMCPFromConfig(config)
      }
    }

    "fail on empty API key values" in {
      val configString = """
        api-keys {
          google-maps = ""  # invalid, cannot be empty
          brave-search = "test-brave-key"
          github = "test-github-key"
        }
      """
      
      val config = ConfigFactory.parseString(configString)
      assertThrows[IllegalArgumentException] {
        ConfigLoader.loadAPIKeysFromConfig(config)
      }
    }
  }

  "ConfigLoader.loadOpenAI" - {

    "load valid OpenAI configuration" in {
      val configString = """
        openai {
          api-key = "test-key"
          base-url = "https://api.openai.com/v1"
        }
      """
      
      val config = ConfigFactory.parseString(configString)
      val result = ConfigLoader.loadOpenAIFromConfig(config)
      
      result.apiKey shouldBe "test-key"
      result.baseUrl shouldBe "https://api.openai.com/v1"
    }

    "fail on missing API key" in {
      val configString = """
        openai {
          # api-key missing
          base-url = "https://api.openai.com/v1"
        }
      """
      
      val config = ConfigFactory.parseString(configString)
      assertThrows[IllegalArgumentException] {
        ConfigLoader.loadOpenAIFromConfig(config)
      }
    }

    "fail on empty API key" in {
      val configString = """
        openai {
          api-key = ""
          base-url = "https://api.openai.com/v1"
        }
      """
      
      val config = ConfigFactory.parseString(configString)
      assertThrows[IllegalArgumentException] {
        ConfigLoader.loadOpenAIFromConfig(config)
      }
    }
  }
}
