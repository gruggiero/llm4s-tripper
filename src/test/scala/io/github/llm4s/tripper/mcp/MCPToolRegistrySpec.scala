package io.github.llm4s.tripper.mcp

import cats.effect.IO
import cats.effect.kernel.Resource
import cats.effect.unsafe.implicits.global
import org.llm4s.toolapi._
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers
import org.scalatest.{BeforeAndAfterEach, EitherValues}
import org.scalamock.scalatest.MockFactory

// Stub MCPClient for testing to avoid ScalaMock type parameter issues
class StubMCPClient(healthResult: Boolean) extends MCPClient(null, MCPConfig.test) {
  override def healthCheck: IO[Boolean] = IO.pure(healthResult)
}

class MCPToolRegistrySpec extends AnyFunSuite 
  with Matchers 
  with BeforeAndAfterEach 
  with EitherValues 
  with MockFactory {

  private var mockTransport: MockMCPTransport = scala.compiletime.uninitialized
  private var mockAdapter: MCPToolAdapter = scala.compiletime.uninitialized
  private var testConfig: MCPConfig = scala.compiletime.uninitialized

  override def beforeEach(): Unit = {
    mockTransport = new MockMCPTransport(true)
    mockAdapter = mock[MCPToolAdapter]
    testConfig = MCPConfig.test.copy(enabledTools = Set("test_tool_1", "test_tool_3"))
  }

  test("should initialize successfully and cache tools") {
    // Arrange
    val mockTools = createMockTools()
    (() => mockAdapter.initialize()).expects().returning(Right(()))
    (() => mockAdapter.getTools()).expects().returning(mockTools)

    val registry = new MCPToolRegistry(mockTransport, testConfig, mockAdapter)
    registry.initialize.unsafeRunSync()

    // Act
    val tools = registry.getTools.unsafeRunSync()

    // Assert
    tools should have size 2 // Only enabled tools from config
    tools.map(_.name) should contain allOf ("test_tool_1", "test_tool_3")
  }

  test("should filter tools based on enabledTools configuration") {
    // Arrange
    val allTools = createMockTools()
    
    // Test with empty enabledTools (should include all)
    val mockAdapter1 = mock[MCPToolAdapter]
    (() => mockAdapter1.initialize()).expects().returning(Right(()))
    (() => mockAdapter1.getTools()).expects().returning(allTools)
    
    val configAllEnabled = testConfig.copy(enabledTools = Set.empty)
    val registryAll = new MCPToolRegistry(mockTransport, configAllEnabled, mockAdapter1)
    registryAll.initialize.unsafeRunSync()

    // Assert
    val allCachedTools = registryAll.getTools.unsafeRunSync()
    allCachedTools should have size 3

    // Test with specific enabledTools
    val mockAdapter2 = mock[MCPToolAdapter]
    (() => mockAdapter2.initialize()).expects().returning(Right(()))
    (() => mockAdapter2.getTools()).expects().returning(allTools)
    
    val configSpecific = testConfig.copy(enabledTools = Set("test_tool_2"))
    val registrySpecific = new MCPToolRegistry(mockTransport, configSpecific, mockAdapter2)
    registrySpecific.initialize.unsafeRunSync()

    // Assert
    val specificCachedTools = registrySpecific.getTools.unsafeRunSync()
    specificCachedTools should have size 1
    specificCachedTools.head.name shouldBe "test_tool_2"
  }

  test("should provide CompletionOptions with available tools") {
    // Arrange
    val mockTools = createMockTools()
    (() => mockAdapter.initialize()).expects().returning(Right(()))
    (() => mockAdapter.getTools()).expects().returning(mockTools)

    val registry = new MCPToolRegistry(mockTransport, testConfig, mockAdapter)
    registry.initialize.unsafeRunSync()

    // Act
    val completionOptions = registry.getCompletionOptions.unsafeRunSync()

    // Assert
    completionOptions.tools should have size 2
    completionOptions.tools.map(_.name).sorted shouldBe Seq("test_tool_1", "test_tool_3")
  }

  test("should retrieve specific tool by name") {
    // Arrange
    val mockTools = createMockTools()
    (() => mockAdapter.initialize()).expects().returning(Right(()))
    (() => mockAdapter.getTools()).expects().returning(mockTools)

    val registry = new MCPToolRegistry(mockTransport, testConfig, mockAdapter)
    registry.initialize.unsafeRunSync()

    // Act
    val foundTool = registry.getTool("test_tool_1").unsafeRunSync()
    val notFoundTool = registry.getTool("non_existent_tool").unsafeRunSync()

    // Assert
    foundTool shouldBe defined
    foundTool.get.name shouldBe "test_tool_1"
    notFoundTool shouldBe None
  }

  test("should check if tool is available") {
    // Arrange
    val mockTools = createMockTools()
    (() => mockAdapter.initialize()).expects().returning(Right(()))
    (() => mockAdapter.getTools()).expects().returning(mockTools)

    val registry = new MCPToolRegistry(mockTransport, testConfig, mockAdapter)
    registry.initialize.unsafeRunSync()

    // Act
    val hasTool1 = registry.hasTool("test_tool_1").unsafeRunSync()
    val hasTool2 = registry.hasTool("test_tool_2").unsafeRunSync() // Not enabled
    val hasNonExistent = registry.hasTool("non_existent").unsafeRunSync()

    // Assert
    hasTool1 shouldBe true
    hasTool2 shouldBe false
    hasNonExistent shouldBe false
  }

  test("should refresh tools and update cache") {
    // Arrange
    val initialTools = createMockTools()
    val refreshedTools = createMockTools().take(1) // Only one tool after refresh
    
    (() => mockAdapter.initialize()).expects().returning(Right(())).twice()
    (() => mockAdapter.getTools()).expects().returning(initialTools).once()
    (() => mockAdapter.getTools()).expects().returning(refreshedTools).once()
    (() => mockAdapter.close()).expects().once()

    val registry = new MCPToolRegistry(mockTransport, testConfig, mockAdapter)
    registry.initialize.unsafeRunSync()

    val initialCount = registry.getToolCount.unsafeRunSync()
    initialCount shouldBe 2

    // Act
    registry.refresh.unsafeRunSync()

    // Assert
    val refreshedCount = registry.getToolCount.unsafeRunSync()
    refreshedCount shouldBe 1
  }

  test("should handle initialization failure gracefully") {
    // Arrange
    (() => mockAdapter.initialize()).expects().returning(Left("Connection failed"))

    val registry = new MCPToolRegistry(mockTransport, testConfig, mockAdapter)

    // Act
    registry.initialize.unsafeRunSync()

    // Assert
    val cachedTools = registry.getTools.unsafeRunSync()
    cachedTools shouldBe empty
    registry.getToolCount.unsafeRunSync() shouldBe 0
  }

  test("should delegate health check to MCP client") {
    // Arrange
    (() => mockAdapter.initialize()).expects().returning(Right(()))
    (() => mockAdapter.getTools()).expects().returning(Seq.empty)
    
    // Use a mock transport that returns true for health check
    val healthyTransport = new MockMCPTransport(true)
    val registry = new MCPToolRegistry(healthyTransport, testConfig, mockAdapter)
    registry.initialize.unsafeRunSync()

    // Act
    val isHealthy = registry.healthCheck.unsafeRunSync()

    // Assert
    isHealthy shouldBe true
  }

  test("should track last refresh time") {
    // Arrange
    val mockTools = createMockTools()
    (() => mockAdapter.initialize()).expects().returning(Right(()))
    (() => mockAdapter.getTools()).expects().returning(mockTools)

    val registry = new MCPToolRegistry(mockTransport, testConfig, mockAdapter)

    val beforeRefresh = System.currentTimeMillis()
    
    // Act
    registry.initialize.unsafeRunSync()
    val afterRefresh = System.currentTimeMillis()

    // Assert
    val lastRefreshTime = registry.getLastRefreshTime.unsafeRunSync()
    lastRefreshTime should be >= beforeRefresh
    lastRefreshTime should be <= afterRefresh
  }

  test("should close and cleanup resources") {
    // Arrange
    val mockTools = createMockTools()
    (() => mockAdapter.initialize()).expects().returning(Right(()))
    (() => mockAdapter.getTools()).expects().returning(mockTools)
    (() => mockAdapter.close()).expects().once()

    val registry = new MCPToolRegistry(mockTransport, testConfig, mockAdapter)
    registry.initialize.unsafeRunSync()

    // Verify tools are cached
    registry.getToolCount.unsafeRunSync() shouldBe 2

    // Act
    registry.close.unsafeRunSync()

    // Assert
    registry.getToolCount.unsafeRunSync() shouldBe 0
    registry.getLastRefreshTime.unsafeRunSync() shouldBe 0L
  }

  test("should create and use resource successfully") {
    // Arrange
    val mockTools = createMockTools()
    (() => mockAdapter.initialize()).expects().returning(Right(()))
    (() => mockAdapter.getTools()).expects().returning(mockTools)
    (() => mockAdapter.close()).expects().once()

    // Create resource directly with mocked dependencies
    val resource = Resource.make(
      IO.delay(new MCPToolRegistry(mockTransport, testConfig, mockAdapter))
        .flatTap(registry => registry.initialize)
    )(registry => IO.delay(registry.close.unsafeRunSync()))

    // Act
    val result = resource.use { _registry =>
      for {
        _ <- IO.delay(_registry.getToolCount.unsafeRunSync() shouldBe 2)
        tools <- _registry.getTools
        _ <- IO.delay(tools.map(_.name).sorted shouldBe Seq("test_tool_1", "test_tool_3"))
      } yield "success"
    }.unsafeRunSync()

    // Assert
    result shouldBe "success"
  }

  test("should handle resource cleanup on error") {
    // Arrange
    (() => mockAdapter.initialize()).expects().returning(Left("Initialization failed"))
    (() => mockAdapter.close()).expects().once()

    // Create resource directly with mocked dependencies
    val resource = Resource.make(
      IO.delay(new MCPToolRegistry(mockTransport, testConfig, mockAdapter))
        .flatTap(registry => registry.initialize)
    )(registry => IO.delay(registry.close.unsafeRunSync()))

    // Act & Assert
    assertThrows[RuntimeException] {
      resource.use { case _ =>
        IO.raiseError(new RuntimeException("Should not reach here"))
      }.unsafeRunSync()
    }
  }

  private def createMockTools(): Seq[ToolFunction[?, ?]] = {
    Seq(
      createMockTool("test_tool_1", "First test tool"),
      createMockTool("test_tool_2", "Second test tool"),
      createMockTool("test_tool_3", "Third test tool")
    )
  }

  private def createMockTool(name: String, description: String): ToolFunction[String, String] = {
    ToolBuilder[String, String](
      name = name,
      description = description,
      schema = StringSchema(description)
    ).withHandler { extractor =>
      extractor.getString("").map(_ => s"Executed $name")
    }.build()
  }
}
