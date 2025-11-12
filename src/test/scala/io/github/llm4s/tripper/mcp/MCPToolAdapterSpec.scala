package io.github.llm4s.tripper.mcp

import cats.effect.IO
import io.circe._
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers
import org.scalatest.EitherValues
import org.llm4s.toolapi._
import org.http4s.client.Client
import org.http4s.HttpApp

class MCPToolAdapterSpec extends AnyFunSuite with Matchers with EitherValues {

  // Create dummy HTTP client and config for testing
  private val dummyHttpClient = Client.fromHttpApp(HttpApp.notFound[IO])
  private val dummyConfig = MCPConfig.default

  def createMockTools(): List[MCPTool] = List(
    MCPTool(
      name = "search",
      description = "Search the web for information",
      inputSchema = parseObject("""
      {
        "type": "object",
        "properties": {
          "query": {"type": "string", "description": "Search query"},
          "limit": {"type": "integer", "description": "Maximum number of results", "default": 5}
        },
        "required": ["query"]
      }
      """)
    ),
    MCPTool(
      name = "ping",
      description = "Simple ping tool to test connectivity",
      inputSchema = parseObject("""
      {
        "type": "object",
        "properties": {},
        "required": []
      }
      """)
    ),
    MCPTool(
      name = "fetch_url",
      description = "Fetch content from a URL",
      inputSchema = parseObject("""
      {
        "type": "object",
        "properties": {
          "url": {"type": "string", "description": "URL to fetch"}
        },
        "required": ["url"]
      }
      """)
    )
  )

  // Mock MCP client for testing using composition instead of inheritance
  class MockMCPClient {
    def listTools: IO[List[MCPTool]] = IO.pure(createMockTools())

    def invokeTool(name: String, arguments: Json): IO[MCPToolResult] = name match {
      case "search" =>
        val query = arguments.hcursor.downField("query").as[String]
        if (query.isLeft) {
          IO.raiseError(MCPClientError("Missing required argument: query", new RuntimeException("Missing required argument: query")))
        } else {
          val limit = arguments.hcursor.downField("limit").as[Int].getOrElse(5)
          IO.pure(MCPToolResult(
            content = List(MCPContent(`type` = "text", text = Some(s"Found ${limit} results for query: ${query.getOrElse("")}"), data = None, mimeType = None)),
            isError = Some(false)
          ))
        }
      case "ping" =>
        IO.pure(MCPToolResult(
          content = List(MCPContent(`type` = "text", text = Some("pong"), data = None, mimeType = None)),
          isError = Some(false)
        ))
      case "fetch_url" =>
        val url = arguments.hcursor.downField("url").as[String]
        if (url.isLeft) {
          IO.raiseError(MCPClientError("Missing required argument: url", new RuntimeException("Missing required argument: url")))
        } else {
          IO.pure(MCPToolResult(
            content = List(MCPContent(`type` = "text", text = Some(s"Fetched content from: ${url.getOrElse("")}"), data = None, mimeType = None)),
            isError = Some(false)
          ))
        }
      case _ =>
        IO.raiseError(MCPClientError(s"Unknown tool: $name", new RuntimeException(s"Unknown tool: $name")))
    }

    def healthCheck: IO[Boolean] = IO.pure(true)
  }

  // Create a mock that implements the MCPClient interface
  def createMockMCPClient(): MCPClient = new MCPClient(dummyHttpClient, dummyConfig) {
    val mock = new MockMCPClient()
    override def listTools: IO[List[MCPTool]] = mock.listTools
    override def invokeTool(name: String, arguments: Json): IO[MCPToolResult] = mock.invokeTool(name, arguments)
    override def healthCheck: IO[Boolean] = mock.healthCheck
  }

  // Create a failing mock client for error testing
  def createFailingMCPClient(): MCPClient = new MCPClient(dummyHttpClient, dummyConfig) {
    override def listTools: IO[List[MCPTool]] = IO.raiseError(new RuntimeException("Connection failed"))
    override def invokeTool(name: String, arguments: Json): IO[MCPToolResult] = IO.raiseError(new RuntimeException("Not implemented"))
    override def healthCheck: IO[Boolean] = IO.pure(false)
  }

  // Create an error mock client that throws on invoke
  def createErrorInvokeMCPClient(): MCPClient = new MCPClient(dummyHttpClient, dummyConfig) {
    override def listTools: IO[List[MCPTool]] = IO.pure(List(
      MCPTool("error_tool", "Tool that always fails", parseObject("""{"type": "object", "properties": {}, "required": []}"""))
    ))
    override def invokeTool(name: String, arguments: Json): IO[MCPToolResult] = 
      IO.raiseError(MCPClientError("Tool execution failed", new RuntimeException("Tool execution failed")))
    override def healthCheck: IO[Boolean] = IO.pure(false)
  }

  // Create an error mock client that returns error results
  def createErrorResultMCPClient(): MCPClient = new MCPClient(dummyHttpClient, dummyConfig) {
    override def listTools: IO[List[MCPTool]] = IO.pure(List(
      MCPTool("error_tool", "Tool that returns error", parseObject("""{"type": "object", "properties": {}, "required": []}"""))
    ))
    override def invokeTool(name: String, arguments: Json): IO[MCPToolResult] = 
      IO.pure(MCPToolResult(
        content = List(MCPContent(`type` = "text", text = Some("Tool error occurred"), data = None, mimeType = None)),
        isError = Some(true)
      ))
    override def healthCheck: IO[Boolean] = IO.pure(false)
  }

  // Create schema test clients
  def createStringSchemaClient(): MCPClient = new MCPClient(dummyHttpClient, dummyConfig) {
    override def listTools: IO[List[MCPTool]] = IO.pure(List(
      MCPTool("string_tool", "Tool with string parameter", parseObject("""{"type": "string", "description": "A string parameter", "minLength": 1, "maxLength": 100}"""))
    ))
    override def invokeTool(name: String, arguments: Json): IO[MCPToolResult] = IO.pure(MCPToolResult(
      content = List(MCPContent(`type` = "text", text = Some("success"), data = None, mimeType = None)),
      isError = Some(false)
    ))
    override def healthCheck: IO[Boolean] = IO.pure(true)
  }

  def createIntegerSchemaClient(): MCPClient = new MCPClient(dummyHttpClient, dummyConfig) {
    override def listTools: IO[List[MCPTool]] = IO.pure(List(
      MCPTool("int_tool", "Tool with integer parameter", parseObject("""{"type": "integer", "description": "An integer parameter", "minimum": 1, "maximum": 10}"""))
    ))
    override def invokeTool(name: String, arguments: Json): IO[MCPToolResult] = IO.pure(MCPToolResult(
      content = List(MCPContent(`type` = "text", text = Some("success"), data = None, mimeType = None)),
      isError = Some(false)
    ))
    override def healthCheck: IO[Boolean] = IO.pure(true)
  }

  def createBooleanSchemaClient(): MCPClient = new MCPClient(dummyHttpClient, dummyConfig) {
    override def listTools: IO[List[MCPTool]] = IO.pure(List(
      MCPTool("bool_tool", "Tool with boolean parameter", parseObject("""{"type": "boolean", "description": "A boolean parameter"}"""))
    ))
    override def invokeTool(name: String, arguments: Json): IO[MCPToolResult] = IO.pure(MCPToolResult(
      content = List(MCPContent(`type` = "text", text = Some("success"), data = None, mimeType = None)),
      isError = Some(false)
    ))
    override def healthCheck: IO[Boolean] = IO.pure(true)
  }

  def createArraySchemaClient(): MCPClient = new MCPClient(dummyHttpClient, dummyConfig) {
    override def listTools: IO[List[MCPTool]] = IO.pure(List(
      MCPTool("array_tool", "Tool with array parameter", parseObject("""{"type": "array", "description": "An array parameter", "items": {"type": "string"}, "minItems": 1, "maxItems": 5}"""))
    ))
    override def invokeTool(name: String, arguments: Json): IO[MCPToolResult] = IO.pure(MCPToolResult(
      content = List(MCPContent(`type` = "text", text = Some("success"), data = None, mimeType = None)),
      isError = Some(false)
    ))
    override def healthCheck: IO[Boolean] = IO.pure(true)
  }

  def parseObject(jsonStr: String): Json = {
    import io.circe.parser._
    parse(jsonStr).getOrElse(Json.obj())
  }

  test("MCPToolAdapter should initialize successfully") {
    val mockTools = createMockTools()
    val transport = MockMCPTransport(healthResult = true, tools = mockTools)
    val adapter = MCPToolAdapter(transport)
    
    val result = adapter.initialize()
    result shouldBe Right(())
    
    adapter.getTools().length shouldBe 3
  }

  test("MCPToolAdapter should fail initialization when MCP client throws error") {
    val transport = MockMCPTransport(healthResult = false, tools = List.empty)
    val adapter = MCPToolAdapter(transport)
    val result = adapter.initialize()
    
    result.left.value should include("Failed to initialize MCP transport")
  }

  test("MCPToolAdapter should convert tools to llm4s ToolFunction") {
    val mockTools = createMockTools()
    val transport = MockMCPTransport(healthResult = true, tools = mockTools)
    val adapter = MCPToolAdapter(transport)
    
    adapter.initialize()
    val tools = adapter.getTools()
    
    tools should have length 3
    
    // Check search tool conversion
    val searchTool = tools.find(_.name == "search").get
    searchTool.name shouldBe "search"
    searchTool.description shouldBe "Search the web for information"
    
    // Check ping tool conversion
    val pingTool = tools.find(_.name == "ping").get
    pingTool.name shouldBe "ping"
    pingTool.description shouldBe "Simple ping tool to test connectivity"
    
    // Check fetch_url tool conversion
    val fetchTool = tools.find(_.name == "fetch_url").get
    fetchTool.name shouldBe "fetch_url"
    fetchTool.description shouldBe "Fetch content from a URL"
  }

  test("MCPToolAdapter should handle object schema conversion") {
    val mockTools = createMockTools()
    val transport = MockMCPTransport(healthResult = true, tools = mockTools)
    val adapter = MCPToolAdapter(transport)
    
    adapter.initialize()
    val searchTool = adapter.getTools().find(_.name == "search").get
    
    // The schema should be an ObjectSchema
    searchTool.schema shouldBe a[ObjectSchema[?]]
    val objSchema = searchTool.schema.asInstanceOf[ObjectSchema[?]]
    
    // Check properties
    objSchema.properties should have length 2
    objSchema.properties.map(_.name).sorted shouldBe Seq("limit", "query")
    
    // Check required fields
    objSchema.properties.filter(_.required).map(_.name) shouldBe Seq("query")
  }

  test("MCPToolAdapter should handle empty object schema conversion") {
    val mockTools = createMockTools()
    val transport = MockMCPTransport(healthResult = true, tools = mockTools)
    val adapter = MCPToolAdapter(transport)
    
    adapter.initialize()
    val pingTool = adapter.getTools().find(_.name == "ping").get
    
    // The schema should be an ObjectSchema with no properties
    pingTool.schema shouldBe a[ObjectSchema[?]]
    val objSchema = pingTool.schema.asInstanceOf[ObjectSchema[?]]
    
    objSchema.properties shouldBe empty
    objSchema.properties.filter(_.required) shouldBe empty
  }

  test("MCPToolAdapter should execute search tool successfully") {
    val mockTools = createMockTools()
    val transport = MockMCPTransport(healthResult = true, tools = mockTools)
    val adapter = MCPToolAdapter(transport)
    
    adapter.initialize()
    val searchTool = adapter.getTools().find(_.name == "search").get
    
    // Execute tool with valid arguments
    val args = ujson.Obj("query" -> ujson.Str("test query"), "limit" -> ujson.Num(10))
    val result = searchTool.execute(args)
    
    result shouldBe Right(ujson.Str("Found 10 results for query: test query"))
  }

  test("MCPToolAdapter should execute ping tool successfully") {
    val mockTools = createMockTools()
    val transport = MockMCPTransport(healthResult = true, tools = mockTools)
    val adapter = MCPToolAdapter(transport)
    
    adapter.initialize()
    val pingTool = adapter.getTools().find(_.name == "ping").get
    
    // Execute tool with empty arguments
    val args = ujson.Obj()
    val result = pingTool.execute(args)
    
    result shouldBe Right(ujson.Str("pong"))
  }

  test("MCPToolAdapter should execute fetch_url tool successfully") {
    val mockTools = createMockTools()
    val transport = MockMCPTransport(healthResult = true, tools = mockTools)
    val adapter = MCPToolAdapter(transport)
    
    adapter.initialize()
    val fetchTool = adapter.getTools().find(_.name == "fetch_url").get
    
    // Execute tool with URL argument
    val args = ujson.Obj("url" -> ujson.Str("https://example.com"))
    val result = fetchTool.execute(args)
    
    result shouldBe Right(ujson.Str("Fetched content from: https://example.com"))
  }

  test("MCPToolAdapter should handle missing required arguments") {
    val mockTools = createMockTools()
    val transport = MockMCPTransport(healthResult = true, tools = mockTools)
    val adapter = MCPToolAdapter(transport)
    
    adapter.initialize()
    val searchTool = adapter.getTools().find(_.name == "search").get
    
    // Execute tool without required 'query' argument
    val args = ujson.Obj("limit" -> ujson.Num(10))
    val result = searchTool.execute(args)
    
    result shouldBe Left(ToolCallError.InvalidArguments(List("Unexpected error: Missing required argument: query")))
  }

  test("MCPToolAdapter should handle tool execution errors") {
    val errorTools = List(
      MCPTool(
        name = "error_tool",
        description = "Tool that always fails",
        inputSchema = parseObject("""{"type": "object", "properties": {}, "required": []}""")
      )
    )
    val transport = MockMCPTransport(healthResult = true, tools = errorTools)
    val adapter = MCPToolAdapter(transport)
    adapter.initialize()
    val errorTool = adapter.getTools().find(_.name == "error_tool").get
    
    val args = ujson.Obj()
    val result = errorTool.execute(args)
    
    result shouldBe Left(ToolCallError.InvalidArguments(List("Unexpected error: Tool execution failed")))
  }

  test("MCPToolAdapter should convert string schema correctly") {
    val stringTools = List(
      MCPTool(
        name = "string_tool",
        description = "A string parameter",
        inputSchema = parseObject("""{"type": "string", "description": "A string parameter", "minLength": 1, "maxLength": 100}""")
      )
    )
    val transport = MockMCPTransport(healthResult = true, tools = stringTools)
    val adapter = MCPToolAdapter(transport)
    adapter.initialize()
    val stringTool = adapter.getTools().find(_.name == "string_tool").get
    
    stringTool.schema shouldBe a[StringSchema]
    val schema = stringTool.schema.asInstanceOf[StringSchema]
    schema.description shouldBe "A string parameter"
    schema.minLength shouldBe Some(1)
    schema.maxLength shouldBe Some(100)
  }

  test("MCPToolAdapter should convert integer schema correctly") {
    val intTools = List(
      MCPTool(
        name = "int_tool",
        description = "An integer parameter",
        inputSchema = parseObject("""{"type": "integer", "description": "An integer parameter", "minimum": 1, "maximum": 10}""")
      )
    )
    val transport = MockMCPTransport(healthResult = true, tools = intTools)
    val adapter = MCPToolAdapter(transport)
    adapter.initialize()
    val intTool = adapter.getTools().find(_.name == "int_tool").get
    
    intTool.schema shouldBe a[IntegerSchema]
    val schema = intTool.schema.asInstanceOf[IntegerSchema]
    schema.description shouldBe "An integer parameter"
    schema.minimum shouldBe Some(1)
    schema.maximum shouldBe Some(10)
  }

  test("MCPToolAdapter should convert boolean schema correctly") {
    val boolTools = List(
      MCPTool(
        name = "bool_tool",
        description = "A boolean parameter",
        inputSchema = parseObject("""{"type": "boolean", "description": "A boolean parameter"}""")
      )
    )
    val transport = MockMCPTransport(healthResult = true, tools = boolTools)
    val adapter = MCPToolAdapter(transport)
    adapter.initialize()
    val boolTool = adapter.getTools().find(_.name == "bool_tool").get
    
    boolTool.schema shouldBe a[BooleanSchema]
    val schema = boolTool.schema.asInstanceOf[BooleanSchema]
    schema.description shouldBe "A boolean parameter"
  }

  test("MCPToolAdapter should handle array schema conversion") {
    val arrayTools = List(
      MCPTool(
        name = "array_tool",
        description = "An array parameter",
        inputSchema = parseObject("""{"type": "array", "description": "An array parameter", "minItems": 1, "maxItems": 5}""")
      )
    )
    val transport = MockMCPTransport(healthResult = true, tools = arrayTools)
    val adapter = MCPToolAdapter(transport)
    adapter.initialize()
    val arrayTool = adapter.getTools().find(_.name == "array_tool").get
    
    arrayTool.schema shouldBe a[ArraySchema[?]]
    val schema = arrayTool.schema.asInstanceOf[ArraySchema[?]]
    schema.description shouldBe "An array parameter"
    schema.minItems shouldBe Some(1)
    schema.maxItems shouldBe Some(5)
  }

  test("MCPToolAdapter should provide factory methods") {
    val mockTools = createMockTools()
    val transport = MockMCPTransport(healthResult = true, tools = mockTools)
    
    // Test apply method
    val adapter1 = MCPToolAdapter(transport)
    adapter1 shouldBe a[MCPToolAdapter]
    
    // Test createAndInitialize method
    val adapter2 = MCPToolAdapter.createAndInitialize(transport)
    adapter2 shouldBe a[Right[?, MCPToolAdapter]]
    adapter2.value shouldBe a[MCPToolAdapter]
    
    // Test close method
    val closeTransport = MockMCPTransport(healthResult = true, tools = mockTools)
    val adapter = MCPToolAdapter(closeTransport)
    adapter.close()
    // Should not throw exception
  }

  test("MCPToolAdapter should close properly") {
    val mockTools = createMockTools()
    val transport = MockMCPTransport(healthResult = true, tools = mockTools)
    val adapter = MCPToolAdapter(transport)
    
    adapter.initialize()
    adapter.getTools() should have length 3
    
    adapter.close()
    // Should not throw exception
  }

  test("MCPToolAdapter should throw exception if trying to get tools without re-initializing") {
    val mockTools = createMockTools()
    val transport = MockMCPTransport(healthResult = true, tools = mockTools)
    val adapter = MCPToolAdapter(transport)
    
    adapter.initialize()
    adapter.getTools() should have length 3
    
    adapter.close()
    
    // After closing, should throw exception if trying to get tools without re-initializing
    assertThrows[IllegalStateException] {
      adapter.getTools()
    }
  }
}
