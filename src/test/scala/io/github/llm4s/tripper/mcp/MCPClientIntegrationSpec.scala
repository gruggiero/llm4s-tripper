package io.github.llm4s.tripper.mcp

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import com.dimafeng.testcontainers.GenericContainer
import com.dimafeng.testcontainers.scalatest.TestContainerForAll
import io.circe.Json
import io.circe.parser._
import org.http4s.ember.client.EmberClientBuilder
import org.scalatest.EitherValues
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers
import org.testcontainers.containers.wait.strategy.Wait
import java.time.Duration

import scala.concurrent.duration._

class MCPClientIntegrationSpec extends AnyFreeSpec with Matchers with EitherValues with TestContainerForAll {

  override val containerDef: GenericContainer.Def[GenericContainer] = GenericContainer.Def(
    dockerImage = "mock-mcp-server:latest",
    exposedPorts = Seq(9011),
    waitStrategy = Wait.forHttp("/health").withStartupTimeout(Duration.ofSeconds(30))
  )

  "MCPClient Integration Tests" - {
    
    "should connect to real MCP server in Docker and list tools" in withContainers { containers =>
      val container = containers.container
      val host = container.getHost()
      val port = container.getMappedPort(9011)
      
      val config = MCPConfig(
        host = host,
        port = port,
        timeout = 10.seconds,
        maxRetries = 3,
        retryDelay = 1.second
      )
      
      val result = EmberClientBuilder.default[IO].build.use { httpClient =>
        val mcpClient = MCPClient.create(httpClient, config)
        mcpClient.listTools
      }.unsafeRunSync()
      
      result should not be empty
      result.length should be >= 3
      
      val toolNames = result.map(_.name)
      toolNames should contain("search")
      toolNames should contain("ping")
      toolNames should contain("fetch_url")
      
      // Verify tool structure
      val searchTool = result.find(_.name == "search").get
      searchTool.description should include("Search")
      searchTool.inputSchema shouldBe a[Json]
    }

    "should invoke search tool on real MCP server" in withContainers { containers =>
      val container = containers.container
      val host = container.getHost()
      val port = container.getMappedPort(9011)
      
      val config = MCPConfig(
        host = host,
        port = port,
        timeout = 10.seconds,
        maxRetries = 3,
        retryDelay = 1.second
      )
      
      val searchArgs = parse("""{"query": "Paris restaurants", "limit": 2}""").toOption.get
      
      val result = EmberClientBuilder.default[IO].build.use { httpClient =>
        val mcpClient = MCPClient.create(httpClient, config)
        mcpClient.invokeTool("search", searchArgs)
      }.unsafeRunSync()
      
      result.isError shouldBe Some(false)
      result.content should not be empty
      
      val textContent = result.content.find(_.`type` == "text")
      textContent should be(defined)
      textContent.get.text.get should include("Paris restaurants")
      textContent.get.text.get should include("Result 1")
    }

    "should invoke ping tool on real MCP server" in withContainers { containers =>
      val container = containers.container
      val host = container.getHost()
      val port = container.getMappedPort(9011)
      
      val config = MCPConfig(
        host = host,
        port = port,
        timeout = 10.seconds,
        maxRetries = 3,
        retryDelay = 1.second
      )
      
      val emptyArgs = parse("""{}""").toOption.get
      
      val result = EmberClientBuilder.default[IO].build.use { httpClient =>
        val mcpClient = MCPClient.create(httpClient, config)
        mcpClient.invokeTool("ping", emptyArgs)
      }.unsafeRunSync()
      
      result.isError shouldBe Some(false)
      result.content should not be empty
      
      val textContent = result.content.find(_.`type` == "text")
      textContent should be(defined)
      textContent.get.text.get shouldBe "pong"
    }

    "should handle tool invocation errors on real MCP server" in withContainers { containers =>
      val container = containers.container
      val host = container.getHost()
      val port = container.getMappedPort(9011)
      
      val config = MCPConfig(
        host = host,
        port = port,
        timeout = 10.seconds,
        maxRetries = 3,
        retryDelay = 1.second
      )
      
      val invalidArgs = parse("""{}""").toOption.get
      
      val result = EmberClientBuilder.default[IO].build.use { httpClient =>
        val mcpClient = MCPClient.create(httpClient, config)
        mcpClient.invokeTool("fetch_url", invalidArgs)
      }.unsafeRunSync()
      
      result.isError shouldBe Some(true)
      result.content should not be empty
      
      val textContent = result.content.find(_.`type` == "text")
      textContent should be(defined)
      textContent.get.text.get should include("URL parameter is required")
    }

    "should handle unknown tool errors on real MCP server" in withContainers { containers =>
      val container = containers.container
      val host = container.getHost()
      val port = container.getMappedPort(9011)
      
      val config = MCPConfig(
        host = host,
        port = port,
        timeout = 10.seconds,
        maxRetries = 3,
        retryDelay = 1.second
      )
      
      val args = parse("""{}""").toOption.get
      
      val result = EmberClientBuilder.default[IO].build.use { httpClient =>
        val mcpClient = MCPClient.create(httpClient, config)
        mcpClient.invokeTool("unknown_tool", args)
      }.attempt.unsafeRunSync()
      
      result.isLeft shouldBe true
      result.left.value shouldBe a[MCPClientError]
      result.left.value.asInstanceOf[MCPClientError].message should include("Failed to execute MCP request")
    }

    "should perform health check on real MCP server" in withContainers { containers =>
      val container = containers.container
      val host = container.getHost()
      val port = container.getMappedPort(9011)
      
      val config = MCPConfig(
        host = host,
        port = port,
        timeout = 10.seconds,
        maxRetries = 3,
        retryDelay = 1.second
      )
      
      val result = EmberClientBuilder.default[IO].build.use { httpClient =>
        val mcpClient = MCPClient.create(httpClient, config)
        mcpClient.healthCheck
      }.unsafeRunSync()
      
      result shouldBe true
    }

    "should handle connection timeout to non-existent server" in {
      val config = MCPConfig(
        host = "localhost",
        port = 9999, // Non-existent port
        timeout = 2.seconds,
        maxRetries = 1,
        retryDelay = 100.millis
      )
      
      val result = EmberClientBuilder.default[IO].build.use { httpClient =>
        val mcpClient = MCPClient.create(httpClient, config)
        mcpClient.listTools.attempt
      }.unsafeRunSync()
      
      result.isLeft shouldBe true
      result.left.value shouldBe a[MCPClientError]
    }

    "should handle malformed tool arguments gracefully" in withContainers { containers =>
      val container = containers.container
      val host = container.getHost()
      val port = container.getMappedPort(9011)
      
      val config = MCPConfig(
        host = host,
        port = port,
        timeout = 10.seconds,
        maxRetries = 3,
        retryDelay = 1.second
      )
      
      // Missing required "query" parameter
      val incompleteArgs = parse("""{"limit": 5}""").toOption.get
      
      val result = EmberClientBuilder.default[IO].build.use { httpClient =>
        val mcpClient = MCPClient.create(httpClient, config)
        mcpClient.invokeTool("search", incompleteArgs)
      }.unsafeRunSync()
      
      // The mock server should handle this gracefully
      result.content should not be empty
    }
  }
}
