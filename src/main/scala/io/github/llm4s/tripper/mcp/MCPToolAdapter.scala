package io.github.llm4s.tripper.mcp

import cats.effect.unsafe.implicits.global
import io.circe._
import org.llm4s.toolapi._
import upickle.default._

/**
 * Adapter that converts MCP tools from our transport layer to llm4s ToolFunction format.
 * Implements the llm4s MCPClient trait to integrate with the llm4s tool system.
 */
class MCPToolAdapter(
  transport: MCPTransport
) extends org.llm4s.mcp.MCPClient {
  
  private var initializedTools: Seq[ToolFunction[?, ?]] = Seq.empty
  private var isInitialized: Boolean = false

  /**
   * Initializes the MCP connection and loads available tools.
   */
  override def initialize(): Either[String, Unit] = {
    try {
      val tools = transport.listTools().unsafeRunSync()
      initializedTools = tools.map(convertMCPToolToToolFunction)
      isInitialized = true
      Right(())
    } catch {
      case e: Exception => Left(s"Failed to initialize MCP transport: ${e.getMessage}")
    }
  }

  /**
   * Retrieves all available tools from the MCP server.
   * Returns tools converted to the llm4s ToolFunction format.
   */
  override def getTools(): Seq[ToolFunction[?, ?]] = {
    if (!isInitialized) {
      throw new IllegalStateException("MCPToolAdapter not initialized. Call initialize() first.")
    }
    initializedTools
  }

  /**
   * Closes the MCP client connection and releases resources.
   */
  override def close(): Unit = {
    isInitialized = false
    initializedTools = Seq.empty
    // Note: Resource cleanup handled by MCPClient's Resource management
  }

  /**
   * Converts an MCPTool to a ToolFunction.
   * This is the core conversion logic that bridges MCP to llm4s.
   */
  private def convertMCPToolToToolFunction(mcpTool: MCPTool): ToolFunction[?, ?] = {
    val schema = convertMCPSchemaToLLM4SSchema(mcpTool.inputSchema)
    
    ToolBuilder[Any, String](mcpTool.name, mcpTool.description, schema.asInstanceOf[SchemaDefinition[Any]])
      .withHandler { extractor =>
        try {
          // Convert llm4s parameters to MCP JSON format
          val mcpArguments = convertExtractorToMCPArguments(extractor, mcpTool.inputSchema)
          
          // Execute the tool via transport
          val invokeRequest = Json.obj(
            "jsonrpc" -> Json.fromString("2.0"),
            "id" -> Json.fromString(s"invoke-${mcpTool.name}"),
            "method" -> Json.fromString("tools/call"),
            "params" -> Json.obj(
              "name" -> Json.fromString(mcpTool.name),
              "arguments" -> mcpArguments
            )
          )
          
          val responseJson = transport.sendRequest(invokeRequest).unsafeRunSync()
          // Extract the result field from JSON-RPC response
          val resultJson = responseJson.hcursor.downField("result").focus.getOrElse(responseJson)
          val result = resultJson.as[MCPToolResult] match {
            case Right(r) => r
            case Left(e) => throw new RuntimeException(s"Failed to parse tool result: $e")
          }
          
          // Convert MCP result to llm4s format
          convertMCPResultToLLM4SResult(result)
        } catch {
          case e: MCPClientError => Left(s"MCP tool execution failed: ${e.getMessage}")
          case e: Exception => Left(s"Unexpected error: ${e.getMessage}")
        }
      }
      .build()
  }

  /**
   * Converts MCP JSON Schema to llm4s SchemaDefinition.
   * Handles common JSON Schema types and maps them to llm4s schema types.
   */
  private def convertMCPSchemaToLLM4SSchema(mcpSchema: Json): SchemaDefinition[?] = {
    // Extract schema type
    val schemaType = mcpSchema.hcursor.downField("type").as[String].toOption.getOrElse("object")
    val description = mcpSchema.hcursor.downField("description").as[String].toOption.getOrElse("")
    
    schemaType match {
      case "string" => 
        StringSchema(
          description = description,
          enumValues = mcpSchema.hcursor.downField("enum").as[Seq[String]].toOption,
          minLength = mcpSchema.hcursor.downField("minLength").as[Int].toOption,
          maxLength = mcpSchema.hcursor.downField("maxLength").as[Int].toOption
        )
        
      case "integer" =>
        IntegerSchema(
          description = description,
          minimum = mcpSchema.hcursor.downField("minimum").as[Int].toOption,
          maximum = mcpSchema.hcursor.downField("maximum").as[Int].toOption,
          exclusiveMinimum = mcpSchema.hcursor.downField("exclusiveMinimum").as[Int].toOption,
          exclusiveMaximum = mcpSchema.hcursor.downField("exclusiveMaximum").as[Int].toOption,
          multipleOf = mcpSchema.hcursor.downField("multipleOf").as[Int].toOption
        )
        
      case "number" =>
        NumberSchema(
          description = description,
          isInteger = false,
          minimum = mcpSchema.hcursor.downField("minimum").as[Double].toOption,
          maximum = mcpSchema.hcursor.downField("maximum").as[Double].toOption,
          exclusiveMinimum = mcpSchema.hcursor.downField("exclusiveMinimum").as[Double].toOption,
          exclusiveMaximum = mcpSchema.hcursor.downField("exclusiveMaximum").as[Double].toOption,
          multipleOf = mcpSchema.hcursor.downField("multipleOf").as[Double].toOption
        )
        
      case "boolean" =>
        BooleanSchema(description = description)
        
      case "array" =>
        val itemsSchema = mcpSchema.hcursor.downField("items").as[Json].toOption
        val itemSchemaDef = itemsSchema.map(convertMCPSchemaToLLM4SSchema).getOrElse(
          StringSchema("Array item") // fallback
        )
        ArraySchema(
          description = description,
          itemSchema = itemSchemaDef.asInstanceOf[SchemaDefinition[Any]],
          minItems = mcpSchema.hcursor.downField("minItems").as[Int].toOption,
          maxItems = mcpSchema.hcursor.downField("maxItems").as[Int].toOption,
          uniqueItems = mcpSchema.hcursor.downField("uniqueItems").as[Boolean].toOption.getOrElse(false)
        )
        
      case "object" =>
        val properties = mcpSchema.hcursor.downField("properties").as[JsonObject].toOption.getOrElse(JsonObject.empty)
        val required = mcpSchema.hcursor.downField("required").as[Seq[String]].toOption.getOrElse(Seq.empty)
        
        val propertyDefs = properties.toIterable.map { case (name, propSchema) =>
          val propSchemaDef = convertMCPSchemaToLLM4SSchema(propSchema)
          PropertyDefinition(name, propSchemaDef, required.contains(name))
        }.toSeq
        
        ObjectSchema(
          description = description,
          properties = propertyDefs,
          additionalProperties = mcpSchema.hcursor.downField("additionalProperties").as[Boolean].toOption.getOrElse(false)
        )
        
      case _ =>
        // Fallback for unknown types
        StringSchema(description = description)
    }
  }

  /**
   * Converts SafeParameterExtractor to MCP arguments JSON.
   * Extracts parameters from the llm4s tool call format and converts to MCP JSON.
   */
  private def convertExtractorToMCPArguments(extractor: SafeParameterExtractor, mcpSchema: Json): Json = {
    val schemaType = mcpSchema.hcursor.downField("type").as[String].toOption.getOrElse("object")
    
    schemaType match {
      case "object" =>
        val properties = mcpSchema.hcursor.downField("properties").as[JsonObject].toOption.getOrElse(JsonObject.empty)
        val objFields = properties.toIterable.map { case (name, propSchema) =>
          val propType = propSchema.hcursor.downField("type").as[String].toOption.getOrElse("string")
          val value = extractValueFromExtractor(extractor, name, propType)
          name -> value
        }.toMap
        Json.fromJsonObject(JsonObject.fromMap(objFields))
        
      case "string" =>
        extractor.getString("").fold(_ => Json.Null, Json.fromString)
        
      case "integer" =>
        extractor.getInt("").fold(_ => Json.Null, Json.fromInt)
        
      case "number" =>
        extractor.getDouble("").fold(_ => Json.Null, Json.fromDoubleOrNull)
        
      case "boolean" =>
        extractor.getBoolean("").fold(_ => Json.Null, Json.fromBoolean)
        
      case _ =>
        Json.Null
    }
  }

  /**
   * Extracts a value from SafeParameterExtractor based on the expected type.
   */
  private def extractValueFromExtractor(extractor: SafeParameterExtractor, path: String, expectedType: String): Json = {
    expectedType match {
      case "string" => extractor.getString(path).fold(_ => Json.Null, Json.fromString)
      case "integer" => extractor.getInt(path).fold(_ => Json.Null, Json.fromInt)
      case "number" => extractor.getDouble(path).fold(_ => Json.Null, Json.fromDoubleOrNull)
      case "boolean" => extractor.getBoolean(path).fold(_ => Json.Null, Json.fromBoolean)
      case "array" => extractor.getArray(path).fold(_ => Json.Null, arr => {
        import io.circe.parser._
        parse(ujson.write(arr)).getOrElse(Json.Null)
      })
      case "object" => extractor.getObject(path).fold(_ => Json.Null, obj => {
        // Convert ujson.Obj to circe.Json by parsing the string representation
        import io.circe.parser._
        parse(ujson.write(obj)).getOrElse(Json.Null)
      })
      case _ => Json.Null
    }
  }

  /**
   * Converts MCPToolResult to llm4s tool result format.
   * Maps MCP content to the expected return type for llm4s ToolFunction.
   */
  private def convertMCPResultToLLM4SResult(result: MCPToolResult): Either[String, String] = {
    if (result.isError.getOrElse(false)) {
      val errorMessage = result.content.flatMap(_.text).headOption.getOrElse("Unknown MCP error")
      Left(errorMessage)
    } else {
      val successMessage = result.content.flatMap(_.text).headOption.getOrElse("Tool executed successfully")
      Right(successMessage)
    }
  }
}

object MCPToolAdapter {
  
  /**
   * Creates a new MCPToolAdapter with the given MCPTransport.
   */
  def apply(transport: MCPTransport): MCPToolAdapter = {
    new MCPToolAdapter(transport)
  }
  
  /**
   * Creates and initializes an MCPToolAdapter in one step.
   */
  def createAndInitialize(transport: MCPTransport): Either[String, MCPToolAdapter] = {
    val adapter = new MCPToolAdapter(transport)
    adapter.initialize().map(_ => adapter)
  }
}
