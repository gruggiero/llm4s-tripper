package io.github.llm4s.tripper.config

import cats.effect.IO
import com.typesafe.config.{Config, ConfigFactory}
import pureconfig.*
import pureconfig.error.ConfigReaderException

/**
 * Configuration loader with validation and error handling.
 */
object ConfigLoader {
  
  /**
   * Load configuration from the default sources (application.conf, system properties, environment variables).
   */
  def load: IO[TripperConfig] = {
    IO.delay {
      val config = ConfigFactory.load()
      loadFromConfig(config)
    }.handleErrorWith {
      case e: ConfigReaderException[_] =>
        IO.raiseError(ConfigurationError(s"Configuration parsing failed: ${e.getMessage}"))
      case e: Exception =>
        IO.raiseError(ConfigurationError(s"Failed to load configuration: ${e.getMessage}"))
    }
  }
  
  /**
   * Load configuration with a default fallback if loading fails.
   */
  def loadWithDefault(default: TripperConfig): IO[TripperConfig] = {
    load.recoverWith {
      case _: ConfigurationError => IO.pure(default)
    }
  }
  
  /**
   * Load configuration from a specific Config object.
   * Made public for testing purposes.
   */
  def loadFromConfig(config: Config): TripperConfig = {
    val tripperConfig = ConfigSource.fromConfig(config).at("tripper").load[TripperConfig] match {
      case Right(config) => config
      case Left(failures) => throw new ConfigReaderException[TripperConfig](failures)
    }
    
    // Validate the loaded configuration
    validate(tripperConfig)
  }
  
  /**
   * Validate configuration values and throw exceptions for invalid configurations.
   */
  private def validate(config: TripperConfig): TripperConfig = {
    // Validate LLM configurations
    validateLLMConfig(config.llm.planner, "planner")
    validateLLMConfig(config.llm.researcher, "researcher")
    
    // Validate persona configurations
    validatePersonaConfig(config.personas.planner, "planner")
    validatePersonaConfig(config.personas.researcher, "researcher")
    
    // Validate workflow configuration
    validateWorkflowConfig(config.workflow)
    
    // Validate output configuration
    validateOutputConfig(config.output)
    
    // Validate budget configuration
    validateBudgetConfig(config.budget)
    
    config
  }
  
  /**
   * Validate LLM model configuration.
   */
  private def validateLLMConfig(config: LLMModelConfig, role: String): Unit = {
    require(config.provider.nonEmpty, s"LLM $role provider cannot be empty")
    require(config.model.nonEmpty, s"LLM $role model cannot be empty")
    require(config.temperature >= 0.0 && config.temperature <= 2.0, 
      s"LLM $role temperature must be between 0.0 and 2.0, got ${config.temperature}")
    require(config.maxTokens > 0, s"LLM $role maxTokens must be positive, got ${config.maxTokens}")
  }
  
  /**
   * Validate persona configuration.
   */
  private def validatePersonaConfig(config: PersonaConfig, role: String): Unit = {
    require(config.role.nonEmpty, s"Persona $role role cannot be empty")
    require(config.goal.nonEmpty, s"Persona $role goal cannot be empty")
    require(config.backstory.nonEmpty, s"Persona $role backstory cannot be empty")
  }
  
  /**
   * Validate workflow configuration.
   */
  private def validateWorkflowConfig(config: WorkflowConfig): Unit = {
    require(config.maxConcurrency > 0, s"Workflow maxConcurrency must be positive, got ${config.maxConcurrency}")
    require(config.maxConcurrency <= 50, s"Workflow maxConcurrency should not exceed 50, got ${config.maxConcurrency}")
    require(config.timeout.toMillis > 0, s"Workflow timeout must be positive, got ${config.timeout}")
  }
  
  /**
   * Validate output configuration.
   */
  private def validateOutputConfig(config: OutputConfig): Unit = {
    require(config.wordCount > 0, s"Output wordCount must be positive, got ${config.wordCount}")
    require(config.imageWidth > 0, s"Output imageWidth must be positive, got ${config.imageWidth}")
  }
  
  /**
   * Validate budget configuration.
   */
  private def validateBudgetConfig(config: BudgetConfig): Unit = {
    require(config.maxTokensPerRequest > 0, s"Budget maxTokensPerRequest must be positive, got ${config.maxTokensPerRequest}")
    require(config.confirmationThreshold >= 0.0, s"Budget confirmationThreshold must be non-negative, got ${config.confirmationThreshold}")
  }
  
  /**
   * Validate MCP configuration.
   */
  private def validateMCPConfig(config: MCPConfig): Unit = {
    require(config.timeout.toMillis > 0, s"MCP timeout must be positive, got ${config.timeout}")
    require(config.enabledServers.nonEmpty, s"MCP enabledServers cannot be empty")
    
    // Validate that enabled servers is a valid comma-separated list
    val serverNames = config.enabledServers.split(",").map(_.trim).filter(_.nonEmpty)
    require(serverNames.nonEmpty, s"MCP enabledServers must contain at least one valid server name")
    
    // Validate server names against known servers
    val knownServers = Set("google-maps", "brave-search", "wikipedia", "puppeteer", "openbnb-airbnb", "airbnb", "fetch")
    val invalidServers = serverNames.filterNot(knownServers.contains)
    require(invalidServers.isEmpty, s"MCP enabledServers contains unknown servers: ${invalidServers.mkString(", ")}")
  }
  
  /**
   * Validate API keys configuration.
   */
  private def validateAPIKeysConfig(config: APIKeysConfig): Unit = {
    // API keys are optional (can be None for development), but if present they should be non-empty
    config.googleMaps.foreach(key => require(key.nonEmpty, "Google Maps API key cannot be empty"))
    config.braveSearch.foreach(key => require(key.nonEmpty, "Brave Search API key cannot be empty"))
    config.github.foreach(key => require(key.nonEmpty, "GitHub API key cannot be empty"))
  }
  
  /**
   * Load OpenAI-specific configuration.
   */
  def loadOpenAI: IO[OpenAIConfig] = {
    IO.delay {
      val config = ConfigFactory.load()
      ConfigSource.fromConfig(config).at("openai").load[OpenAIConfig] match {
        case Right(openAIConfig) => 
          validateOpenAIConfig(openAIConfig)
          openAIConfig
        case Left(failures) => 
          throw new ConfigReaderException[OpenAIConfig](failures)
      }
    }.handleErrorWith {
      case e: ConfigReaderException[_] =>
        IO.raiseError(ConfigurationError(s"OpenAI configuration parsing failed: ${e.getMessage}"))
      case e: Exception =>
        IO.raiseError(ConfigurationError(s"Failed to load OpenAI configuration: ${e.getMessage}"))
    }
  }

  /**
   * Load MCP-specific configuration.
   */
  def loadMCP: IO[MCPConfig] = {
    IO.delay {
      val config = ConfigFactory.load()
      ConfigSource.fromConfig(config).at("mcp").load[MCPConfig] match {
        case Right(mcpConfig) => 
          validateMCPConfig(mcpConfig)
          mcpConfig
        case Left(failures) => 
          throw new ConfigReaderException[MCPConfig](failures)
      }
    }.handleErrorWith {
      case e: ConfigReaderException[_] =>
        IO.raiseError(ConfigurationError(s"MCP configuration parsing failed: ${e.getMessage}"))
      case e: Exception =>
        IO.raiseError(ConfigurationError(s"Failed to load MCP configuration: ${e.getMessage}"))
    }
  }

  /**
   * Load API keys configuration.
   */
  def loadAPIKeys: IO[APIKeysConfig] = {
    IO.delay {
      val config = ConfigFactory.load()
      ConfigSource.fromConfig(config).at("api-keys").load[APIKeysConfig] match {
        case Right(apiKeysConfig) => 
          validateAPIKeysConfig(apiKeysConfig)
          apiKeysConfig
        case Left(failures) => 
          throw new ConfigReaderException[APIKeysConfig](failures)
      }
    }.handleErrorWith {
      case e: ConfigReaderException[_] =>
        IO.raiseError(ConfigurationError(s"API keys configuration parsing failed: ${e.getMessage}"))
      case e: Exception =>
        IO.raiseError(ConfigurationError(s"Failed to load API keys configuration: ${e.getMessage}"))
    }
  }
  
  /**
   * Load OpenAI configuration from a specific Config object.
   * Made public for testing purposes.
   */
  def loadOpenAIFromConfig(config: Config): OpenAIConfig = {
    ConfigSource.fromConfig(config).at("openai").load[OpenAIConfig] match {
      case Right(openAIConfig) => 
        validateOpenAIConfig(openAIConfig)
        openAIConfig
      case Left(failures) => 
        // Check if the failure is due to missing API key
        val isMissingApiKey = failures.toList.exists(_.toString.toLowerCase.contains("api-key"))
        if (isMissingApiKey) {
          throw new IllegalArgumentException("OpenAI API key cannot be empty. Set OPENAI_API_KEY environment variable.")
        } else {
          throw new ConfigReaderException[OpenAIConfig](failures)
        }
    }
  }
  
  /**
   * Validate OpenAI configuration.
   */
  private def validateOpenAIConfig(config: OpenAIConfig): Unit = {
    require(config.apiKey.nonEmpty, "OpenAI API key cannot be empty. Set OPENAI_API_KEY environment variable.")
    require(config.baseUrl.nonEmpty, "OpenAI base URL cannot be empty")
  }
  
  /**
   * Load MCP configuration from a specific Config object.
   * Made public for testing purposes.
   */
  def loadMCPFromConfig(config: Config): MCPConfig = {
    ConfigSource.fromConfig(config).at("mcp").load[MCPConfig] match {
      case Right(mcpConfig) => 
        validateMCPConfig(mcpConfig)
        mcpConfig
      case Left(failures) => 
        throw new ConfigReaderException[MCPConfig](failures)
    }
  }
  
  /**
   * Load API keys configuration from a specific Config object.
   * Made public for testing purposes.
   */
  def loadAPIKeysFromConfig(config: Config): APIKeysConfig = {
    ConfigSource.fromConfig(config).at("api-keys").load[APIKeysConfig] match {
      case Right(apiKeysConfig) => 
        validateAPIKeysConfig(apiKeysConfig)
        apiKeysConfig
      case Left(failures) => 
        throw new ConfigReaderException[APIKeysConfig](failures)
    }
  }

  /**
   * Load MCP tools rate limits configuration.
   */
  def loadMCPToolsRateLimits: IO[MCPToolsRateLimits] = {
    IO.delay {
      val config = ConfigFactory.load()
      ConfigSource.fromConfig(config).at("mcp-tools").load[MCPToolsRateLimits] match {
        case Right(rateLimits) => rateLimits
        case Left(failures)    => throw new ConfigReaderException[MCPToolsRateLimits](failures)
      }
    }
  }
}

/**
 * Configuration error type.
 */
case class ConfigurationError(message: String) extends Exception(message)
