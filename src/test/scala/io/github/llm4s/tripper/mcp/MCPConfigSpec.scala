package io.github.llm4s.tripper.mcp

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers
import scala.concurrent.duration._

class MCPConfigSpec extends AnyFreeSpec with Matchers {

  "MCPConfig" - {
    "should create default configuration" in {
      val config = MCPConfig.default
      
      config.host shouldBe "localhost"
      config.port shouldBe 9011
      config.enabledTools shouldBe Set.empty
      config.timeout shouldBe 30.seconds
      config.maxRetries shouldBe 3
      config.retryDelay shouldBe 1.second
    }

    "should generate correct base URL" in {
      val config = MCPConfig(host = "example.com", port = 8080)
      config.baseUrl shouldBe "http://example.com:8080"
    }

    "should enable all tools when enabledTools is empty" in {
      val config = MCPConfig(enabledTools = Set.empty)
      
      config.isToolEnabled("any_tool") shouldBe true
      config.isToolEnabled("search") shouldBe true
      config.isToolEnabled("fetch") shouldBe true
    }

    "should enable only specified tools" in {
      val config = MCPConfig(enabledTools = Set("search", "fetch"))
      
      config.isToolEnabled("search") shouldBe true
      config.isToolEnabled("fetch") shouldBe true
      config.isToolEnabled("wikipedia") shouldBe false
      config.isToolEnabled("unknown_tool") shouldBe false
    }

    "should handle custom timeout and retry settings" in {
      val config = MCPConfig(
        timeout = 60.seconds,
        maxRetries = 5,
        retryDelay = 2.seconds
      )
      
      config.timeout shouldBe 60.seconds
      config.maxRetries shouldBe 5
      config.retryDelay shouldBe 2.seconds
    }
  }

  "MCPConfig.test" - {
    "should create test configuration" in {
      val config = MCPConfig.test
      
      config.host shouldBe "localhost"
      config.port shouldBe 9012 // Different from default
      config.timeout shouldBe 5.seconds
      config.maxRetries shouldBe 1
      config.retryDelay shouldBe 100.millis
    }

    "should have test-specific settings" in {
      val config = MCPConfig.test
      
      config.timeout should be <(MCPConfig.default.timeout)
      config.maxRetries should be <(MCPConfig.default.maxRetries)
      config.retryDelay should be <(MCPConfig.default.retryDelay)
    }
  }

  "MCPConfig.production" - {
    "should create production configuration" in {
      val config = MCPConfig.production
      
      config.host shouldBe "localhost" // Real MCP server
      config.port shouldBe 9011
      config.timeout shouldBe 60.seconds
      config.maxRetries shouldBe 5
      config.retryDelay shouldBe 2.seconds
    }

    "should have production-appropriate settings" in {
      val config = MCPConfig.production
      
      config.timeout should be >(MCPConfig.default.timeout)
      config.maxRetries should be >(MCPConfig.default.maxRetries)
      config.retryDelay should be >(MCPConfig.default.retryDelay)
      config.host shouldBe "localhost" // Same as default for now
    }
  }

  "Configuration validation" - {
    "should handle valid port numbers" in {
      val config = MCPConfig(port = 80)
      config.baseUrl shouldBe "http://localhost:80"
    }

    "should handle valid host names" in {
      val config = MCPConfig(host = "api.mcp.example.com")
      config.baseUrl shouldBe "http://api.mcp.example.com:9011"
    }

    "should handle zero timeout" in {
      val config = MCPConfig(timeout = 0.seconds)
      config.timeout shouldBe 0.seconds
    }

    "should handle zero retries" in {
      val config = MCPConfig(maxRetries = 0)
      config.maxRetries shouldBe 0
    }
  }

  "Tool filtering" - {
    "should work with complex tool names" in {
      val config = MCPConfig(enabledTools = Set("brave_web_search", "google_maps_distance"))
      
      config.isToolEnabled("brave_web_search") shouldBe true
      config.isToolEnabled("google_maps_distance") shouldBe true
      config.isToolEnabled("brave_web") shouldBe false // Partial match shouldn't work
      config.isToolEnabled("google_maps") shouldBe false // Partial match shouldn't work
    }

    "should be case sensitive" in {
      val config = MCPConfig(enabledTools = Set("Search"))
      
      config.isToolEnabled("Search") shouldBe true
      config.isToolEnabled("search") shouldBe false
      config.isToolEnabled("SEARCH") shouldBe false
    }

    "should handle empty tool names" in {
      val config = MCPConfig(enabledTools = Set(""))
      
      config.isToolEnabled("") shouldBe true
      config.isToolEnabled("search") shouldBe false
    }
  }
}
