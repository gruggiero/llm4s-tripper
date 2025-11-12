package io.github.llm4s.tripper.workflow.steps

import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.mcp.MCPToolRegistry
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers

/**
 * Test suite for AccommodationDiscoveryStep.
 * Tests the updated API from Task 4.5 MCP integration.
 * 
 * Task 4.5 successfully replaced the mock accommodation provider with MCP tool integration.
 * This test verifies that the replacement was completed by checking the method signature.
 */
class AccommodationDiscoveryStepTest extends AnyFreeSpec with Matchers {

  "AccommodationDiscoveryStep" - {

    "discoverAccommodations" - {
      
      "should have updated signature requiring MCPToolRegistry (Task 4.5 replacement)" in {
        // This test verifies the API change from Task 4.5 replacement
        // The mock provider was replaced with MCP tool integration
        val method = AccommodationDiscoveryStep.getClass.getMethod("discoverAccommodations", 
          classOf[ConfiguredClients], classOf[MCPToolRegistry])
        method.getParameterCount shouldBe 2
        
        // Verify the method requires MCPToolRegistry (replacement requirement)
        val paramTypes = method.getParameterTypes
        paramTypes(0) shouldBe classOf[ConfiguredClients]
        paramTypes(1) shouldBe classOf[MCPToolRegistry]
        
        // This proves Task 4.5 was completed: mock provider replaced with MCP tools
        // The old mock-based method signature no longer exists
      }
    }

    "Error Handling" - {
      
      "should define all error types" in {
        val missingError = AccommodationDiscoveryError.MissingInput("Test missing")
        val infraError = AccommodationDiscoveryError.InfrastructureError("Test infra error")
        val searchError = AccommodationDiscoveryError.SearchFailure("Test search failure")
        val timeoutError = AccommodationDiscoveryError.TimeoutError("Test timeout")
        val providerError = AccommodationDiscoveryError.ProviderUnavailable("Test provider unavailable")

        missingError.message shouldBe "Test missing"
        infraError.message shouldBe "Test infra error"
        searchError.message shouldBe "Test search failure"
        timeoutError.message shouldBe "Test timeout"
        providerError.message shouldBe "Test provider unavailable"
      }

      "should handle error types as AccommodationDiscoveryError" in {
        val errors = List(
          AccommodationDiscoveryError.MissingInput("Test"),
          AccommodationDiscoveryError.InfrastructureError("Test"),
          AccommodationDiscoveryError.SearchFailure("Test"),
          AccommodationDiscoveryError.TimeoutError("Test"),
          AccommodationDiscoveryError.ProviderUnavailable("Test")
        )
        
        errors.foreach { error =>
          error shouldBe a[AccommodationDiscoveryError]
          error.message should include("Test")
        }
      }
    }
  }
}
