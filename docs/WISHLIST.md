# llm4s-tripper Wishlist

This document contains feature requests and enhancements that are not yet implemented but would be valuable additions to the project.

---

## Priority: HIGH

### 1. Anthropic Provider Support

**Current State**: The `LLMClientFactory` only supports OpenAI. Anthropic, Azure, and OpenRouter throw `UnsupportedOperationException`.

**Goal**: Add full Anthropic Claude support as an alternative LLM provider.

#### Implementation Details

**File to Modify**: `src/main/scala/io/github/llm4s/tripper/llm/LLMClientFactory.scala`

```scala
/**
 * Create Anthropic configuration using environment variables.
 */
private def createAnthropicConfig(modelConfig: LLMModelConfig): ProviderConfig = {
  import org.llm4s.llmconnect.config.AnthropicConfig
  
  val apiKey: String = sys.env.getOrElse("ANTHROPIC_API_KEY", 
    throw new LLMClientCreationError(
      "ANTHROPIC_API_KEY environment variable not set",
      new IllegalArgumentException("missing-api-key")
    )
  )
  
  AnthropicConfig(
    apiKey = apiKey,
    model = modelConfig.model
  )
}
```

**Configuration Changes** (`application.conf`):

```hocon
tripper {
  llm {
    planner {
      provider = "anthropic"
      provider = ${?LLM_PLANNER_PROVIDER}
      model = "claude-3-5-sonnet-20241022"
      model = ${?LLM_PLANNER_MODEL}
      # ... rest of config
    }
  }
}
```

**Environment Variables**:
```bash
export ANTHROPIC_API_KEY=your_anthropic_api_key
export LLM_PLANNER_PROVIDER=anthropic
export LLM_PLANNER_MODEL=claude-3-5-sonnet-20241022
```

**Supported Anthropic Models**:
- `claude-3-5-sonnet-20241022` - Best balance of intelligence and speed
- `claude-3-opus-20240229` - Most capable, slower
- `claude-3-haiku-20240307` - Fastest, most cost-effective

**Testing Checklist**:
- [ ] Verify `AnthropicConfig` exists in llm4s library
- [ ] Test API key validation
- [ ] Test model configuration
- [ ] Verify response parsing matches OpenAI format
- [ ] Add integration test with mock Anthropic responses

**Estimated Effort**: 2-4 hours

---

### 2. End-to-End Testing with Real MCP Servers

**Current State**: Unit tests pass but no integration tests against real MCP servers.

**Goal**: Create a test suite that validates the complete workflow with real MCP servers.

#### Implementation Details

**New File**: `src/test/scala/io/github/llm4s/tripper/integration/RealMCPIntegrationTest.scala`

```scala
package io.github.llm4s.tripper.integration

import cats.effect.IO
import cats.effect.testing.scalatest.AsyncIOSpec
import org.scalatest.freespec.AsyncFreeSpec
import org.scalatest.matchers.should.Matchers

/**
 * Integration tests that require real MCP servers and API keys.
 * Run with: sbt "testOnly *RealMCPIntegrationTest" 
 * 
 * Requires environment variables:
 * - GOOGLE_MAPS_API_KEY
 * - BRAVE_API_KEY
 * - OPENAI_API_KEY
 */
class RealMCPIntegrationTest extends AsyncFreeSpec with AsyncIOSpec with Matchers {

  // Skip if API keys not available
  private val skipIfNoApiKeys: Boolean = 
    sys.env.get("GOOGLE_MAPS_API_KEY").isEmpty ||
    sys.env.get("OPENAI_API_KEY").isEmpty

  "Google Maps MCP" - {
    "should discover POIs for Paris" ignore {
      // Test implementation
    }
  }
  
  "Complete Workflow" - {
    "should execute all 5 steps with real data" ignore {
      // Test implementation
    }
  }
}
```

**Docker Setup** (`docker-compose.test.yml`):

```yaml
version: '3.8'
services:
  google-maps-mcp:
    image: mcp/google-maps
    environment:
      - GOOGLE_MAPS_API_KEY=${GOOGLE_MAPS_API_KEY}
    stdin_open: true
    
  brave-search-mcp:
    image: mcp/brave-search
    environment:
      - BRAVE_API_KEY=${BRAVE_API_KEY}
    stdin_open: true
```

**Estimated Effort**: 1-2 days

---

### 3. Error Recovery and Resilience

**Current State**: No retry logic or circuit breaker for MCP/LLM failures.

**Goal**: Add resilience patterns for production reliability.

#### Implementation Details

**New File**: `src/main/scala/io/github/llm4s/tripper/resilience/RetryPolicy.scala`

```scala
package io.github.llm4s.tripper.resilience

import cats.effect.IO
import scala.concurrent.duration.*

object RetryPolicy {
  
  /**
   * Retry an IO operation with exponential backoff.
   */
  def withRetry[A](
    operation: IO[A],
    maxRetries: Int = 3,
    initialDelay: FiniteDuration = 1.second,
    maxDelay: FiniteDuration = 30.seconds
  ): IO[A] = {
    def attempt(retriesLeft: Int, delay: FiniteDuration): IO[A] = {
      operation.handleErrorWith { error =>
        if (retriesLeft > 0 && isRetryable(error)) {
          IO.sleep(delay) >> attempt(
            retriesLeft - 1, 
            (delay * 2).min(maxDelay)
          )
        } else {
          IO.raiseError(error)
        }
      }
    }
    attempt(maxRetries, initialDelay)
  }
  
  private def isRetryable(error: Throwable): Boolean = {
    error match {
      case _: java.net.SocketTimeoutException => true
      case _: java.net.ConnectException => true
      case _: java.io.IOException => true
      case _ => false
    }
  }
}
```

**Estimated Effort**: 1 day

---

## Priority: MEDIUM

### 4. Azure OpenAI Provider Support

**Current State**: Throws `UnsupportedOperationException`.

**Goal**: Support Azure-hosted OpenAI models for enterprise deployments.

#### Implementation Details

```scala
private def createAzureConfig(modelConfig: LLMModelConfig): ProviderConfig = {
  import org.llm4s.llmconnect.config.AzureConfig
  
  AzureConfig(
    apiKey = sys.env.getOrElse("AZURE_OPENAI_API_KEY", ""),
    endpoint = sys.env.getOrElse("AZURE_OPENAI_ENDPOINT", ""),
    deploymentName = modelConfig.model,
    apiVersion = sys.env.getOrElse("AZURE_OPENAI_API_VERSION", "2024-02-15-preview")
  )
}
```

**Environment Variables**:
```bash
export AZURE_OPENAI_API_KEY=your_azure_key
export AZURE_OPENAI_ENDPOINT=https://your-resource.openai.azure.com/
export AZURE_OPENAI_API_VERSION=2024-02-15-preview
export LLM_PLANNER_PROVIDER=azure
export LLM_PLANNER_MODEL=your-deployment-name
```

**Estimated Effort**: 2-4 hours

---

### 5. OpenRouter Provider Support

**Current State**: Throws `UnsupportedOperationException`.

**Goal**: Support OpenRouter for access to multiple LLM providers through a single API.

#### Implementation Details

```scala
private def createOpenRouterConfig(modelConfig: LLMModelConfig): ProviderConfig = {
  import org.llm4s.llmconnect.config.OpenRouterConfig
  
  OpenRouterConfig(
    apiKey = sys.env.getOrElse("OPENROUTER_API_KEY", ""),
    model = modelConfig.model,
    siteUrl = sys.env.getOrElse("OPENROUTER_SITE_URL", ""),
    siteName = sys.env.getOrElse("OPENROUTER_SITE_NAME", "llm4s-tripper")
  )
}
```

**Supported Models via OpenRouter**:
- `anthropic/claude-3.5-sonnet`
- `openai/gpt-4-turbo`
- `google/gemini-pro`
- `meta-llama/llama-3-70b-instruct`

**Estimated Effort**: 2-4 hours

---

### 6. HTML/PDF Output Formatting

**Current State**: Only JSON output is supported.

**Goal**: Generate beautiful HTML itineraries and PDF exports.

#### Implementation Details

**New Files**:
- `src/main/scala/io/github/llm4s/tripper/output/HTMLFormatter.scala`
- `src/main/scala/io/github/llm4s/tripper/output/PDFExporter.scala`

**Dependencies** (add to `build.sbt`):
```scala
libraryDependencies ++= Seq(
  "com.openhtmltopdf" % "openhtmltopdf-pdfbox" % "1.0.10",
  "org.scalatags" %% "scalatags" % "0.12.0"
)
```

**CLI Changes**:
```bash
# HTML output
sbt "runMain io.github.llm4s.tripper.Main plan ... --format html -o trip.html"

# PDF output
sbt "runMain io.github.llm4s.tripper.Main plan ... --format pdf -o trip.pdf"
```

**Estimated Effort**: 1-2 days

---

## Priority: LOW

### 7. Caching Layer

**Current State**: No caching; repeated queries hit APIs every time.

**Goal**: Cache POI discovery and research results to reduce API costs.

#### Implementation Details

**New File**: `src/main/scala/io/github/llm4s/tripper/cache/ResultCache.scala`

```scala
package io.github.llm4s.tripper.cache

import cats.effect.IO
import scala.concurrent.duration.*

trait ResultCache[K, V] {
  def get(key: K): IO[Option[V]]
  def put(key: K, value: V, ttl: FiniteDuration): IO[Unit]
  def invalidate(key: K): IO[Unit]
}

object ResultCache {
  def inMemory[K, V]: IO[ResultCache[K, V]] = ???
  def redis[K, V](host: String, port: Int): IO[ResultCache[K, V]] = ???
}
```

**Estimated Effort**: 1-2 days

---

### 8. Parallel POI Research

**Current State**: POIs are researched sequentially.

**Goal**: Research multiple POIs in parallel with concurrency limits.

#### Implementation Details

```scala
import cats.effect.IO
import cats.syntax.parallel.*

def researchPOIsParallel(
  pois: List[PointOfInterest],
  maxConcurrency: Int = 5
): IO[List[ResearchedPOI]] = {
  import cats.effect.std.Semaphore
  
  for {
    semaphore <- Semaphore[IO](maxConcurrency)
    results <- pois.parTraverse { poi =>
      semaphore.permit.use(_ => researchSinglePOI(poi))
    }
  } yield results
}
```

**Estimated Effort**: 4-8 hours

---

### 9. Interactive Web UI

**Current State**: CLI-only interface.

**Goal**: Web-based interface for trip planning with real-time progress updates.

#### Implementation Details

**Technology Stack**:
- Backend: http4s with WebSocket support
- Frontend: React or Svelte
- State: Server-Sent Events for progress updates

**New Module**: `llm4s-tripper-web`

**Estimated Effort**: 1-2 weeks

---

## Contributing

To work on any of these features:

1. Create a branch: `git checkout -b feature/anthropic-provider`
2. Implement the feature following existing code patterns
3. Add tests (unit + integration where applicable)
4. Update documentation
5. Submit a PR

For questions or to claim a feature, open an issue on GitHub.
