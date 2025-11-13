# Real Trip Planning - Technical Implementation Guide

## Overview

This document provides detailed technical specifications and implementation guidance for transforming llm4s-tripper into a production-ready real trip planning application.

**Target Audience**: Developers implementing the real workflow  
**Companion Document**: REAL_TRIP_PLANNING_ROADMAP.md  
**Architecture Style**: Functional programming with Cats Effect, immutable data structures

---

## Architecture Principles

### Core Patterns

1. **Pure Functions**: All business logic in pure functions
2. **IO Monad**: Side effects wrapped in `cats.effect.IO`
3. **Immutable Data**: All domain objects immutable case classes
4. **Error Handling**: Use `Either[Error, Result]` for expected errors
5. **Composition**: Build complex workflows from simple steps

### Key Libraries

- **cats-effect**: Effect system and concurrency
- **llm4s**: LLM client abstraction
- **workflows4s**: Workflow orchestration
- **http4s**: HTTP client for API calls
- **circe**: JSON parsing and serialization
- **pureconfig**: Configuration management

---

## Phase 1: Real MCP-Powered Workflow Steps

### Task 1.1: Real POI Discovery Step

#### Objective
Replace `SimulatedPOIDiscoveryStep` with a real implementation that uses MCP tools to discover actual points of interest.

#### Files to Create/Modify

1. **Create**: `src/main/scala/io/github/llm4s/tripper/workflow/steps/RealPOIDiscoveryStep.scala`
2. **Modify**: `src/main/scala/io/github/llm4s/tripper/workflow/TravelPlanningWorkflow.scala`
3. **Create**: `src/test/scala/io/github/llm4s/tripper/workflow/steps/RealPOIDiscoveryStepSpec.scala`

#### Implementation Details

**Step 1.1.1: Define POI Search Request**

```scala
package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.mcp.MCPClient
import io.github.llm4s.tripper.logging.TripperLogger
import io.github.llm4s.core.ToolInvocation

final case class POISearchRequest(
  destination: String,
  categories: List[String],  // e.g., "restaurant", "museum", "park"
  radius: Int = 5000,  // meters
  maxResults: Int = 20
)
```

**Step 1.1.2: Implement Real POI Discovery**

```scala
object RealPOIDiscoveryStep {
  
  def apply(
    mcpClient: MCPClient,
    logger: TripperLogger[IO]
  ): TravelPlanningState => IO[Either[WorkflowError, TravelPlanningState]] = {
    state: TravelPlanningState =>
      for {
        _ <- logger.info(s"Starting real POI discovery for ${state.travelBrief.map(_.to).getOrElse("unknown")}")
        
        // Extract destination and traveler interests
        destination <- IO.fromOption(
          state.travelBrief.map(_.to)
        )(WorkflowError("Missing travel destination"))
        
        interests = state.travelers.flatMap(_.interests)
        
        // Build search request
        searchRequest = buildSearchRequest(destination, interests)
        
        // Call MCP tool for POI search
        pois <- searchPOIs(mcpClient, searchRequest, logger)
        
        // Filter and rank POIs based on traveler preferences
        rankedPOIs = rankPOIs(pois, state.travelers)
        
        // Create itinerary ideas
        itineraryIdeas = ItineraryIdeas(
          destination = destination,
          pointsOfInterest = rankedPOIs.take(15),
          categories = interests.distinct
        )
        
        _ <- logger.info(s"Discovered ${rankedPOIs.length} POIs")
        
      } yield Right(state.copy(itineraryIdeas = Some(itineraryIdeas)))
  }
  
  private def buildSearchRequest(
    destination: String,
    interests: List[String]
  ): POISearchRequest = {
    val categories = interests.flatMap(interestToCategory)
    POISearchRequest(
      destination = destination,
      categories = if (categories.isEmpty) defaultCategories else categories,
      radius = 5000,
      maxResults = 20
    )
  }
  
  private def interestToCategory(interest: String): List[String] = {
    interest.toLowerCase match {
      case i if i.contains("food") || i.contains("cuisine") => List("restaurant", "cafe")
      case i if i.contains("art") || i.contains("museum") => List("museum", "art_gallery")
      case i if i.contains("history") => List("museum", "historical_site")
      case i if i.contains("nature") || i.contains("park") => List("park", "natural_feature")
      case i if i.contains("shopping") => List("shopping_mall", "store")
      case i if i.contains("nightlife") => List("bar", "night_club")
      case _ => List("tourist_attraction")
    }
  }
  
  private val defaultCategories: List[String] = List(
    "tourist_attraction",
    "museum",
    "restaurant",
    "park"
  )
  
  private def searchPOIs(
    mcpClient: MCPClient,
    request: POISearchRequest,
    logger: TripperLogger[IO]
  ): IO[List[PointOfInterest]] = {
    for {
      _ <- logger.debug(s"Searching POIs: ${request.categories.mkString(", ")}")
      
      // Call MCP tool - using "search" or "places_nearby" tool
      toolInvocation = ToolInvocation(
        toolName = "places_nearby",
        arguments = Map(
          "location" -> request.destination,
          "type" -> request.categories.head,  // Google Places API limitation
          "radius" -> request.radius.toString
        )
      )
      
      result <- mcpClient.executeTool(toolInvocation)
      
      // Parse result into POIs
      pois <- parsePOIsFromMCPResult(result, logger)
      
    } yield pois
  }
  
  private def parsePOIsFromMCPResult(
    result: io.github.llm4s.core.ToolResult,
    logger: TripperLogger[IO]
  ): IO[List[PointOfInterest]] = {
    import io.circe.parser.*
    
    IO.fromEither(
      parse(result.content).flatMap { json =>
        json.hcursor.downField("results").as[List[io.circe.Json]].map { results =>
          results.flatMap { poi =>
            for {
              name <- poi.hcursor.downField("name").as[String].toOption
              category <- poi.hcursor.downField("types").as[List[String]].toOption.map(_.headOption.getOrElse("attraction"))
              rating <- poi.hcursor.downField("rating").as[Double].toOption
              location <- poi.hcursor.downField("vicinity").as[String].toOption
            } yield PointOfInterest(
              name = name,
              category = category,
              description = poi.hcursor.downField("description").as[String].toOption,
              location = location,
              rating = Some(rating),
              estimatedDuration = estimateDuration(category),
              tags = poi.hcursor.downField("types").as[List[String]].toOption.getOrElse(Nil)
            )
          }
        }
      }
    ).handleErrorWith { error =>
      logger.error(s"Failed to parse POI results: ${error.getMessage}") *>
      IO.pure(List.empty[PointOfInterest])
    }
  }
  
  private def estimateDuration(category: String): Int = {
    category.toLowerCase match {
      case c if c.contains("museum") => 120  // 2 hours
      case c if c.contains("restaurant") => 90  // 1.5 hours
      case c if c.contains("park") => 60  // 1 hour
      case c if c.contains("shop") => 45  // 45 minutes
      case _ => 60  // 1 hour default
    }
  }
  
  private def rankPOIs(
    pois: List[PointOfInterest],
    travelers: List[Traveler]
  ): List[PointOfInterest] = {
    val interests = travelers.flatMap(_.interests).map(_.toLowerCase)
    
    pois.sortBy { poi =>
      val matchScore = poi.tags.count(tag => interests.exists(i => tag.toLowerCase.contains(i)))
      val ratingScore = poi.rating.getOrElse(0.0)
      -(matchScore * 10 + ratingScore)  // Negative for descending sort
    }
  }
}
```
**Step 1.1.3: Testing**

Create comprehensive tests in `RealPOIDiscoveryStepSpec.scala`:

```scala
class RealPOIDiscoveryStepSpec extends AnyFunSuite with Matchers {
  test("Real POI Discovery should discover POIs from MCP") {
    // Test with mock MCP client
    // Verify POIs are correctly parsed and ranked
  }
  
  test("Should handle MCP tool failures gracefully") {
    // Test error handling
  }
  
  test("Should rank POIs based on traveler interests") {
    // Test ranking algorithm
  }
}
```

**Step 1.1.4: Integration**

Modify `TravelPlanningWorkflow.scala` to use real step:

```scala
def createRealWorkflow(
  mcpClient: MCPClient,
  llmClient: LLMClient
): IO[TravelPlanningWorkflow] = {
  for {
    logger <- TripperLogger.forWorkflow[IO]
  } yield TravelPlanningWorkflow(
    poiDiscovery = RealPOIDiscoveryStep(mcpClient, logger),  // Real step
    poiResearch = RealPOIResearchStep(llmClient, mcpClient, logger),
    // ... other steps
  )
}
```

---

### Task 1.2-1.5: Additional Real Steps

**Note**: Follow the same pattern as Task 1.1 for:
- **Task 1.2**: RealPOIResearchStep (uses LLM + web search)
- **Task 1.3**: RealTravelPlanGenerationStep (uses LLM for itinerary)
- **Task 1.4**: RealAccommodationDiscoveryStep (uses MCP accommodation tools)
- **Task 1.5**: RealPlanFinalizationStep (uses LLM for final polish)

Each follows the structure:
1. Define request/response types
2. Implement step logic with MCP/LLM calls
3. Add error handling and fallbacks
4. Create comprehensive tests
5. Integrate into workflow

---

## Phase 2: LLM Client Integration

### Task 2.1: LLM Configuration

**File**: `src/main/scala/io/github/llm4s/tripper/llm/LLMConfig.scala`

```scala
package io.github.llm4s.tripper.llm

import pureconfig.*
import pureconfig.generic.derivation.default.*

final case class LLMConfig(
  provider: String,  // "openai" or "anthropic"
  apiKey: String,
  model: String,
  temperature: Double = 0.7,
  maxTokens: Int = 2000,
  timeout: Int = 30  // seconds
) derives ConfigReader

object LLMConfig {
  def load: IO[LLMConfig] = {
    IO.blocking {
      ConfigSource.default.at("llm").loadOrThrow[LLMConfig]
    }
  }
}
```

**Configuration File**: `src/main/resources/application.conf`

```hocon
llm {
  provider = "openai"
  provider = ${?LLM_PROVIDER}
  
  api-key = ""
  api-key = ${?OPENAI_API_KEY}
  
  model = "gpt-4"
  model = ${?LLM_MODEL}
  
  temperature = 0.7
  max-tokens = 2000
  timeout = 30
}
```

### Task 2.2: LLM Client Implementation

**File**: `src/main/scala/io/github/llm4s/tripper/llm/TripperLLMClient.scala`

```scala
package io.github.llm4s.tripper.llm

import cats.effect.IO
import io.github.llm4s.core.*
import io.github.llm4s.openai.OpenAIClient
import io.github.llm4s.anthropic.AnthropicClient

trait TripperLLMClient {
  def chat(messages: List[Message]): IO[String]
  def chatWithTools(messages: List[Message], tools: List[Tool]): IO[Either[String, ToolCall]]
}

object TripperLLMClient {
  def create(config: LLMConfig): IO[TripperLLMClient] = {
    config.provider.toLowerCase match {
      case "openai" => createOpenAIClient(config)
      case "anthropic" => createAnthropicClient(config)
      case other => IO.raiseError(new IllegalArgumentException(s"Unknown LLM provider: $other"))
    }
  }
  
  private def createOpenAIClient(config: LLMConfig): IO[TripperLLMClient] = {
    OpenAIClient.create(config.apiKey, config.model).map { client =>
      new TripperLLMClient {
        def chat(messages: List[Message]): IO[String] = {
          client.chat(messages, temperature = config.temperature, maxTokens = config.maxTokens)
            .map(_.content)
        }
        
        def chatWithTools(messages: List[Message], tools: List[Tool]): IO[Either[String, ToolCall]] = {
          client.chatWithTools(messages, tools, temperature = config.temperature)
        }
      }
    }
  }
  
  // Similar for Anthropic...
}
```

### Task 2.3: Prompt Engineering

**File**: `src/main/scala/io/github/llm4s/tripper/llm/Prompts.scala`

```scala
package io.github.llm4s.tripper.llm

import io.github.llm4s.tripper.domain.*

object Prompts {
  
  def poiResearchPrompt(poi: PointOfInterest, destination: String): String = {
    s"""Research the following point of interest in $destination:
       |
       |Name: ${poi.name}
       |Category: ${poi.category}
       |Location: ${poi.location}
       |
       |Provide:
       |1. A detailed description (2-3 paragraphs)
       |2. Opening hours and best times to visit
       |3. Estimated visit duration
       |4. Tips for visitors
       |5. What makes it special or unique
       |
       |Format your response as JSON with fields: description, openingHours, bestTime, duration, tips, highlights
       |""".stripMargin
  }
  
  def itineraryGenerationPrompt(
    destination: String,
    startDate: String,
    endDate: String,
    pois: List[PointOfInterest],
    travelers: List[Traveler]
  ): String = {
    val travelerInfo = travelers.map { t =>
      s"- ${t.name}: interests=${t.interests.mkString(", ")}, dietary=${t.dietaryRestrictions.mkString(", ")}"
    }.mkString("\n")
    
    val poiList = pois.map { poi =>
      s"- ${poi.name} (${poi.category}): ${poi.description.getOrElse("No description")}"
    }.mkString("\n")
    
    s"""Create a detailed day-by-day travel itinerary for $destination from $startDate to $endDate.
       |
       |Travelers:
       |$travelerInfo
       |
       |Available Points of Interest:
       |$poiList
       |
       |Requirements:
       |1. Create a logical daily schedule considering travel times
       |2. Match activities to traveler interests
       |3. Include meal times at appropriate restaurants
       |4. Balance busy days with relaxation
       |5. Consider opening hours and best visit times
       |6. Group nearby attractions together
       |
       |For each day, provide:
       |- Date
       |- Morning activities (with times)
       |- Lunch recommendation
       |- Afternoon activities (with times)
       |- Dinner recommendation
       |- Evening activities (optional)
       |
       |Format as JSON array of days with activities.
       |""".stripMargin
  }
  
  def planFinalizationPrompt(state: TravelPlanningState): String = {
    s"""Create a comprehensive travel guide summary for a trip to ${state.travelBrief.map(_.to).getOrElse("destination")}.
       |
       |Include:
       |1. Trip overview and highlights
       |2. Important tips and recommendations
       |3. Things to know before you go
       |4. Packing suggestions
       |5. Local customs and etiquette
       |6. Emergency contacts and useful phrases
       |
       |Keep it concise but informative (300-500 words).
       |""".stripMargin
  }
}
```

---

## Phase 3: Real Data Source Integration

### Task 3.1: Google Places API Integration

**Dependencies** (add to `build.sbt`):

```scala
"com.google.maps" % "google-maps-services" % "2.2.0"
```

**File**: `src/main/scala/io/github/llm4s/tripper/external/GooglePlacesClient.scala`

```scala
package io.github.llm4s.tripper.external

import cats.effect.IO
import com.google.maps.GeoApiContext
import com.google.maps.PlacesApi
import com.google.maps.model.*
import io.github.llm4s.tripper.domain.PointOfInterest

class GooglePlacesClient(apiKey: String) {
  
  private val context: GeoApiContext = new GeoApiContext.Builder()
    .apiKey(apiKey)
    .build()
  
  def searchNearby(
    location: String,
    radius: Int,
    placeType: PlaceType
  ): IO[List[PointOfInterest]] = {
    IO.blocking {
      val results = PlacesApi.nearbySearchQuery(context, new LatLng(0, 0))  // TODO: geocode location first
        .radius(radius)
        .`type`(placeType)
        .await()
      
      results.results.toList.map(convertToPointOfInterest)
    }
  }
  
  private def convertToPointOfInterest(place: PlacesSearchResult): PointOfInterest = {
    PointOfInterest(
      name = place.name,
      category = place.types.headOption.map(_.toString).getOrElse("attraction"),
      description = Option(place.vicinity),
      location = place.vicinity,
      rating = Option(place.rating).map(_.toDouble),
      estimatedDuration = 60,
      tags = place.types.map(_.toString).toList
    )
  }
}
```

---

## Phase 4: Workflow Orchestration Updates

### Task 4.1: Workflow Factory

**File**: `src/main/scala/io/github/llm4s/tripper/workflow/WorkflowFactory.scala` (modify)

```scala
object WorkflowFactory {
  
  def createWorkflow(useRealMCP: Boolean): IO[TravelPlanningWorkflow] = {
    if (useRealMCP) createRealWorkflow()
    else createSimulatedWorkflow()
  }
  
  def createRealWorkflow(): IO[TravelPlanningWorkflow] = {
    for {
      mcpConfig <- MCPConfig.load
      llmConfig <- LLMConfig.load
      mcpClient <- MCPClient.create(mcpConfig)
      llmClient <- TripperLLMClient.create(llmConfig)
      logger <- TripperLogger.forWorkflow[IO]
    } yield TravelPlanningWorkflow(
      poiDiscovery = RealPOIDiscoveryStep(mcpClient, logger),
      poiResearch = RealPOIResearchStep(llmClient, mcpClient, logger),
      planGeneration = RealTravelPlanGenerationStep(llmClient, logger),
      accommodationDiscovery = RealAccommodationDiscoveryStep(mcpClient, logger),
      planFinalization = RealPlanFinalizationStep(llmClient, logger)
    )
  }
  
  def createSimulatedWorkflow(): IO[TravelPlanningWorkflow] = {
    // Existing simulated workflow
    IO.pure(TravelPlanningWorkflow(
      poiDiscovery = SimulatedPOIDiscoveryStep,
      // ... other simulated steps
    ))
  }
}
```

### Task 4.2: CLI Integration

**File**: `src/main/scala/io/github/llm4s/tripper/cli/CLI.scala` (modify)

```scala
private def runPlanWorkflow(
  // ... parameters
  useMcpTools: Boolean
): IO[Unit] = {
  for {
    logger <- TripperLogger.forWorkflow[IO]
    
    _ <- if (verbose) logger.info(s"Using ${if (useMcpTools) "real" else "simulated"} workflow") else IO.unit
    
    // Create workflow based on flag
    workflow <- WorkflowFactory.createWorkflow(useMcpTools)
    
    // ... rest of implementation
  } yield ()
}
```

---

## Configuration Reference

### Complete `application.conf`

```hocon
# LLM Configuration
llm {
  provider = "openai"
  provider = ${?LLM_PROVIDER}
  
  api-key = ""
  api-key = ${?OPENAI_API_KEY}
  
  model = "gpt-4"
  model = ${?LLM_MODEL}
  
  temperature = 0.7
  max-tokens = 2000
  timeout = 30
}

# MCP Configuration
mcp {
  gateway-url = "http://localhost:9011"
  gateway-url = ${?MCP_GATEWAY_URL}
  
  timeout = 30
  retry-attempts = 3
}

# Google Places Configuration
google {
  places-api-key = ""
  places-api-key = ${?GOOGLE_PLACES_API_KEY}
}

# Caching Configuration
cache {
  enabled = true
  ttl-seconds = 3600  # 1 hour
  max-size = 1000
}
```

### Environment Variables

Create `.env` file (DO NOT COMMIT):

```bash
# LLM Provider
OPENAI_API_KEY=sk-...
LLM_MODEL=gpt-4
LLM_PROVIDER=openai

# Google Services
GOOGLE_PLACES_API_KEY=AIza...

# MCP Gateway
MCP_GATEWAY_URL=http://localhost:9011

# Feature Flags
USE_REAL_MCP=true
```

---

## Testing Strategy

### Unit Tests

Test each component in isolation:

```scala
class RealPOIDiscoveryStepSpec extends AnyFunSuite {
  test("should parse MCP results correctly") { ... }
  test("should rank POIs by relevance") { ... }
  test("should handle API failures") { ... }
}
```

### Integration Tests

Test with real APIs (use test credentials):

```scala
class RealWorkflowIntegrationSpec extends AnyFunSuite {
  test("should generate real travel plan end-to-end") {
    // This will make real API calls - use sparingly
    val result = runRealWorkflow(testDestination)
    assert(result.isRight)
    assert(result.right.get.pois.nonEmpty)
  }
}
```

### Performance Tests

Measure workflow execution time:

```scala
class WorkflowPerformanceSpec extends AnyFunSuite {
  test("should complete workflow in under 60 seconds") {
    val start = System.currentTimeMillis()
    val result = runWorkflow()
    val duration = System.currentTimeMillis() - start
    assert(duration < 60000)
  }
}
```

---

## Deployment Checklist

### Pre-Deployment

- [ ] All tests passing
- [ ] API credentials configured
- [ ] Rate limiting implemented
- [ ] Error handling tested
- [ ] Logging configured
- [ ] Metrics collection enabled
- [ ] Cost monitoring in place

### Deployment

- [ ] Build Docker image
- [ ] Deploy to staging
- [ ] Run smoke tests
- [ ] Monitor for errors
- [ ] Deploy to production
- [ ] Monitor metrics

### Post-Deployment

- [ ] Verify API costs
- [ ] Check error rates
- [ ] Review performance metrics
- [ ] Collect user feedback
- [ ] Iterate and improve

---

## Cost Optimization

### Strategies

1. **Caching**: Cache POI searches, LLM responses
2. **Rate Limiting**: Prevent excessive API calls
3. **Batch Processing**: Group similar requests
4. **Model Selection**: Use cheaper models where appropriate
5. **Prompt Optimization**: Reduce token usage

### Cost Estimates

Per trip plan (approximate):

- **LLM Calls**: $0.10 - $0.30
  - POI Research: $0.05
  - Itinerary Generation: $0.10
  - Plan Finalization: $0.05
  
- **Google Places API**: $0.05 - $0.10
  - POI Search: $0.05
  - Place Details: $0.05
  
- **Total**: $0.15 - $0.40 per plan

With caching: $0.05 - $0.15 per plan

---

## Monitoring & Observability

### Key Metrics

1. **Performance**:
   - Workflow execution time
   - API response times
   - Cache hit rate

2. **Quality**:
   - POI relevance score
   - Itinerary completeness
   - User satisfaction

3. **Cost**:
   - API calls per plan
   - Cost per plan
   - Monthly spend

4. **Reliability**:
   - Error rate
   - API availability
   - Fallback usage

### Logging

Use structured logging:

```scala
logger.info(
  "workflow_completed",
  "workflow_id" -> workflowId,
  "destination" -> destination,
  "duration_ms" -> duration,
  "poi_count" -> poiCount,
  "cost_usd" -> cost
)
```

---

## Troubleshooting Guide

### Common Issues

**Issue**: API rate limit exceeded  
**Solution**: Implement exponential backoff, use caching

**Issue**: LLM responses not parsing correctly  
**Solution**: Improve prompts, add response validation

**Issue**: Workflow timeout  
**Solution**: Optimize API calls, increase timeout, add parallelization

**Issue**: High costs  
**Solution**: Enable caching, use cheaper models, optimize prompts

---

## Next Steps

1. **Start with Phase 1, Task 1.1**: Implement RealPOIDiscoveryStep
2. **Get API credentials**: OpenAI, Google Places
3. **Test with real data**: Verify POI discovery works
4. **Iterate**: Add remaining steps one by one
5. **Optimize**: Add caching, improve prompts
6. **Deploy**: Follow deployment checklist

---

## Conclusion

This implementation guide provides the technical foundation for building a production-ready real trip planning application. Follow the phases sequentially, test thoroughly, and optimize for cost and performance.

**Key Success Factors**:
- Functional programming principles
- Comprehensive error handling
- Thorough testing
- Cost monitoring
- Iterative improvement

Good luck with the implementation\! 🚀
