# Tripper: Architectural Analysis

## Executive Summary

Tripper is a **travel planning agent** built on the Embabel framework that demonstrates sophisticated agentic AI patterns. It's a Kotlin-based Spring Boot application that orchestrates multiple LLMs, external tools, and domain-driven design to create personalized travel itineraries.

**Core Value Proposition**: Deterministic planning with domain-model-centric agent design, illustrating how to build multi-step AI workflows with explicit state management.

---

## 1. Core Features

### 1.1 Travel Planning Workflow
**What it does**: Creates detailed, personalized travel itineraries based on user preferences.

**Key capabilities**:
- **Journey-based planning**: From point A to B with dates and transport preferences
- **Traveler profiling**: Captures individual interests and preferences
- **Point of Interest (POI) discovery**: Uses web search and mapping tools to find relevant locations
- **Parallel research**: Concurrent investigation of multiple POIs with different LLMs
- **Accommodation search**: Airbnb integration for stay recommendations
- **Interactive maps**: Google Maps links for route visualization
- **Rich content generation**: HTML output with embedded images and links

### 1.2 Multi-LLM Strategy
**What it does**: Uses different LLMs for different cognitive tasks.

**Pattern**:
```kotlin
// Strategic planner (high-quality LLM)
thinkerLlm: gpt-4.1

// Tactical researcher (cost-effective LLM)
researcher.llm: gpt-4.1-mini
```

**Rationale**: Expensive, capable models for planning and synthesis; cheaper models for parallel research tasks.

### 1.3 MCP Tool Integration
**What it does**: Integrates external capabilities through Model Context Protocol.

**Available tools**:
- **Web search** (Brave API): Finding information about destinations
- **Wikipedia**: Historical and cultural context
- **Google Maps**: Distance calculations, routing, location data
- **Puppeteer**: Browser automation for web scraping
- **Airbnb**: Accommodation search and booking links
- **Image search**: Visual content discovery

**Architecture pattern**: Tools run in Docker containers, orchestrated via MCP Gateway on port 9011.

### 1.4 Web Interface
**What it does**: Modern, reactive UI using htmx for seamless interactions.

**Features**:
- Dynamic form for travel brief input
- Real-time processing feedback via Server-Sent Events (SSE)
- HTML-rendered itineraries with embedded images
- OAuth2 authentication (Google) with security toggle
- Responsive design with custom CSS theming

---

## 2. Module Organization & Boundaries

### 2.1 Package Structure

```
com.embabel.tripper/
├── TripperApplication.kt          # Spring Boot entry point + framework config
├── agent/
│   ├── TripperAgent.kt            # Core workflow orchestration
│   └── domain.kt                  # Domain model (value objects, aggregates)
├── config/
│   └── ToolsConfig.kt             # Tool group definitions (MCP integration)
├── util/
│   └── ImageChecker.kt            # Validation utilities (async image checking)
└── web/
    └── JourneyHtmxController.kt   # HTTP endpoints + form handling
```

### 2.2 Boundary Clarity

#### Agent Layer (Business Logic)
- **Responsibility**: Workflow definition, LLM orchestration, domain rules
- **No dependencies on**: Web, HTTP, UI concerns
- **Exposed via**: `@Agent` and `@AchievesGoal` annotations for framework registration

#### Web Layer (Presentation)
- **Responsibility**: HTTP handling, form binding, view rendering
- **Dependencies**: Agent platform for process creation, domain models for data
- **Pattern**: Controller → AgentPlatform → Agent execution

#### Config Layer (Infrastructure)
- **Responsibility**: Tool registration, Spring beans, external service wiring
- **Pattern**: Declarative configuration via `@Bean` and tool filters

#### Domain Layer (Core Model)
- **Responsibility**: Business entities, validation, prompt contributions
- **Key trait**: `PromptContributor` interface for LLM context injection
- **No dependencies**: Pure Kotlin data classes with domain logic

---

## 3. Key Architectural Patterns

### 3.1 Blackboard Pattern (Central to Embabel)
**What it is**: Shared knowledge repository where agents read/write domain objects.

**How Tripper uses it**:
```kotlin
@Action
fun findPointsOfInterest(
    travelBrief: JourneyTravelBrief,  // Read from blackboard
    travelers: Travelers,              // Read from blackboard
    context: OperationContext,
): ItineraryIdeas {                    // Written to blackboard
    // ...
}
```

**Benefits**:
- **Automatic dependency resolution**: Framework determines execution order
- **Type-safe composition**: Actions declare input/output types
- **Testability**: Pure functions with explicit dependencies

### 3.2 Workflow as Actions
**Pattern**: Agent defines discrete `@Action` methods that compose into a workflow.

**Tripper's workflow**:
```
1. confirmExpensiveOperation() → AcceptanceOfCost
2. findPointsOfInterest() → ItineraryIdeas
3. researchPointsOfInterest() → PointOfInterestFindings (parallel)
4. proposeTravelPlan() → ProposedTravelPlan
5. findPlacesToSleep() → TravelPlan (parallel)
6. postProcessHtml() → TravelPlan (final)
```

**Key characteristics**:
- **Declarative**: Actions declare prerequisites via parameters
- **Order-independent**: Framework builds execution graph
- **Goal-oriented**: `@AchievesGoal` marks final state

### 3.3 Parallel Execution
**Pattern**: Use `context.parallelMap()` for concurrent LLM calls.

**Example**:
```kotlin
val poiFindings = context.parallelMap(
    itineraryIdeas.pointsOfInterest,
    maxConcurrency = 12,  // Configurable concurrency limit
) { poi ->
    promptRunner.create<ResearchedPointOfInterest>(
        prompt = "Research ${poi.name}..."
    )
}
```

**Benefits**:
- **Performance**: 12 concurrent research calls vs. sequential
- **Cost efficiency**: Use cheaper LLMs for parallelizable tasks
- **Resource control**: Bounded concurrency prevents API rate limits

### 3.4 Persona-Driven Prompting
**Pattern**: Define LLM personas with role, goal, backstory.

**Configuration**:
```yaml
researcher:
  persona:
    role: Researcher
    goal: Research points of interest for a travel plan
    backstory: >
      You are an expert researcher who can find interesting stories 
      about art, culture, and famous people associated with places
  llm:
    model: gpt-4.1-mini
```

**Usage**:
```kotlin
config.researcher.promptRunner(context)
    .withPromptElements(travelers, config.toolCallControl)
    .withTools(CoreToolGroups.WEB, CoreToolGroups.BROWSER_AUTOMATION)
    .create<ResearchedPointOfInterest>(prompt = "...")
```

**Benefits**:
- **Consistency**: Personas ensure predictable LLM behavior
- **Configurability**: Swap personas/models without code changes
- **Context injection**: `withPromptElements()` adds domain context

### 3.5 Domain-Driven Design
**Pattern**: Rich domain model with behavior and validation.

**Key concepts**:
- **Value objects**: `Traveler`, `PointOfInterest`, `Day` (immutable)
- **Aggregates**: `TravelPlan` (root), `ProposedTravelPlan`, `Stay`
- **Prompt contributors**: Domain objects can inject context into LLM prompts

**Example**:
```kotlin
data class Travelers(
    val travelers: List<Traveler>,
) : PromptContributor {
    override fun contribution(): String =
        if (travelers.isEmpty()) "No information could be found about travelers"
        else "${travelers.size} travelers:\n" + 
             travelers.joinToString("\n") { "${it.name}: ${it.about}" }
}
```

**Benefits**:
- **Self-documenting**: Domain model is the source of truth
- **LLM-ready**: Models know how to represent themselves to LLMs
- **Type safety**: Kotlin's type system enforces invariants

### 3.6 Functional Transformation Pipeline
**Pattern**: Use `StringTransformer` for composable HTML processing.

**Example**:
```kotlin
val processedHtml = StringTransformer.transform(
    html, 
    listOf(
        styleImages,                          // Add CSS classes
        ImageChecker.removeInvalidImageLinks  // Async validation
    )
)
```

**Benefits**:
- **Composability**: Chain transformations
- **Separation of concerns**: Each transformer has single responsibility
- **Testability**: Pure functions for most transformers

---

## 4. API Design Approaches

### 4.1 Annotation-Driven Agent Definition
**Pattern**: Use annotations to declare agent capabilities.

```kotlin
@Agent(description = "Make a detailed travel plan")
class TripperAgent(...)

@AchievesGoal(
    description = "Create a detailed travel plan based on a given travel brief",
    export = Export(
        name = "makeTravelPlan",
        remote = true,  // Enable MCP server exposure
        startingInputTypes = [TravelersAndBrief::class],
    ),
)
@Action
fun postProcessHtml(plan: TravelPlan): TravelPlan
```

**Benefits**:
- **Discoverability**: Framework auto-registers agents
- **Remote access**: `remote = true` exposes via MCP
- **Documentation**: Annotations serve as metadata

### 4.2 Type-Safe LLM Responses
**Pattern**: Use Kotlin data classes with Jackson annotations for structured LLM output.

```kotlin
data class ResearchedPointOfInterest(
    val pointOfInterest: PointOfInterest,
    val research: String,
    val links: List<InternetResource>,
    @param:JsonPropertyDescription("Links to images. Links must be the images themselves, not just links to them.")
    val imageLinks: List<InternetResource>,
) : InternetResources
```

**How it works**:
1. Framework generates JSON schema from data class
2. LLM receives schema and returns structured JSON
3. Jackson deserializes to type-safe Kotlin object

**Benefits**:
- **Type safety**: Compile-time guarantees
- **Self-documenting**: `@JsonPropertyDescription` guides LLM
- **Validation**: Jackson handles deserialization errors

### 4.3 Tool Group Abstraction
**Pattern**: Define reusable tool groups for common capabilities.

```kotlin
@Bean
fun mcpAirbnbToolsGroup(): ToolGroup {
    return McpToolGroup(
        description = ToolGroupDescription(
            description = "Airbnb tools", 
            role = AIRBNB
        ),
        name = "openbnb-airbnb",
        provider = "Docker",
        permissions = setOf(ToolGroupPermission.INTERNET_ACCESS),
        clients = mcpSyncClients,
        filter = { it.toolDefinition.name().contains("airbnb") },
    )
}
```

**Usage**:
```kotlin
.withTools(ToolsConfig.AIRBNB, CoreToolGroups.MATH)
```

**Benefits**:
- **Reusability**: Define once, use in many actions
- **Security**: Explicit permission declarations
- **Filtering**: Select specific tools from MCP servers

### 4.4 Configuration-as-Code
**Pattern**: Externalize agent behavior via YAML configuration.

**Key configurations**:
```yaml
embabel.tripper:
  word-count: 1200              # Output verbosity
  image-width: 850              # Image rendering
  max-concurrency: 12           # Parallel execution limit
  thinker-llm.model: gpt-4.1   # Strategic LLM
  researcher.llm.model: gpt-4.1-mini  # Tactical LLM
```

**Benefits**:
- **Environment-specific tuning**: Dev vs. prod configs
- **Cost control**: Adjust concurrency and LLM choices
- **A/B testing**: Compare model performance without code changes

### 4.5 Progressive Enhancement with htmx
**Pattern**: Server-rendered HTML with htmx for interactivity.

**Example flow**:
1. User submits form → POST `/travel/journey/plan`
2. Controller creates agent process, returns `processing.html`
3. htmx polls via SSE for updates
4. On completion, swaps in `journey-plan.html`

**Benefits**:
- **Simplicity**: No complex frontend framework
- **Progressive enhancement**: Works without JavaScript
- **Real-time feedback**: SSE for long-running processes

---

## 5. Validation and Error Handling

### 5.1 User Confirmation for Expensive Operations
**Pattern**: Explicit user approval for high-cost actions.

```kotlin
@Action
fun confirmExpensiveOperation(
    travelBrief: JourneyTravelBrief,
    travelers: Travelers,
    context: OperationContext
): AcceptanceOfCost {
    val confirmationNeeded = context.last<TravelersAndBrief>() != null
    if (!confirmationNeeded) return AcceptanceOfCost
    
    return confirm(
        AcceptanceOfCost,
        "Go ahead? Building a travel plan will cost up to 20c"
    )
}
```

**Benefits**:
- **Cost transparency**: Users understand LLM expenses
- **Conditional gating**: Only required for MCP-initiated flows
- **Type-safe**: Returns a marker object for blackboard

### 5.2 Async Image Validation
**Pattern**: Validate external resources before displaying to users.

```kotlin
val removeInvalidImageLinks = StringTransformer { html ->
    runBlocking {
        val imgTags = IMG_REX.findAll(html).toList()
        val validationResults = imgTags.map { matchResult ->
            async(Dispatchers.IO) {
                val src = extractSrc(matchResult.value)
                val isValid = src?.let { isImageUrlValid(it) } ?: false
                matchResult to isValid
            }
        }.awaitAll()
        
        validationResults.fold(html) { result, (matchResult, isValid) ->
            if (!isValid) result.replace(matchResult.value, "")
            else result
        }
    }
}
```

**Benefits**:
- **User experience**: No broken images in output
- **Parallel validation**: Async for performance
- **Defensive programming**: LLMs may hallucinate URLs

### 5.3 Domain Validation via Type System
**Pattern**: Use Kotlin's type system for invariants.

**Examples**:
- Sealed interfaces: `sealed interface TravelBrief` (only specific subtypes allowed)
- Non-null types: `val from: String` (cannot be null)
- Immutability: `data class` properties are `val` by default
- Exhaustive when: Compiler ensures all cases handled

**Benefits**:
- **Compile-time safety**: Many errors caught before runtime
- **Self-documenting**: Types encode business rules
- **Refactoring confidence**: Type changes propagate

### 5.4 LLM Output Validation
**Pattern**: JSON schema validation + Jackson deserialization errors.

**How it works**:
1. Framework generates JSON schema from Kotlin data class
2. LLM validates against schema (in-context)
3. Framework attempts deserialization
4. On failure: Framework retries with error feedback to LLM

**Implicit validation**:
```kotlin
data class Day(
    val date: LocalDate,  // Jackson validates ISO-8601 format
    val locationAndCountry: String,  // Non-null ensures value exists
)
```

**Benefits**:
- **Self-healing**: LLM can correct its own mistakes
- **Type safety**: Guaranteed valid objects in code
- **Schema evolution**: Change data class, schema auto-updates

### 5.5 Budget and Resource Limits
**Pattern**: Explicit cost and token limits for agent processes.

```kotlin
val agentProcess = agentPlatform.createAgentProcessFrom(
    agent = agent,
    processOptions = ProcessOptions(
        verbosity = Verbosity(showPrompts = true, showLlmResponses = true),
        budget = Budget(
            tokens = Budget.DEFAULT_TOKEN_LIMIT * 3,  // 3x normal limit
        )
    ),
    travelBrief, travelers
)
```

**Benefits**:
- **Cost control**: Hard limits on token usage
- **Fail-fast**: Stop runaway processes
- **Transparency**: Log prompts and responses for debugging

### 5.6 Error Handling Philosophy
**Approach**: Let it crash (fail-fast) with rich error context.

**Examples**:
- `?: error("No travel agent found")` - Immediate failure with clear message
- Framework handles LLM errors (retries, fallbacks)
- Spring Boot's default error handling for HTTP layer

**Benefits**:
- **Simplicity**: No complex error recovery logic
- **Observability**: Clear failure points in logs
- **Framework trust**: Embabel handles common failure modes

---

## 6. Technology Stack

### 6.1 Core Technologies
- **Language**: Kotlin 2.1.10 (API version 2.1)
- **JVM**: Java 21
- **Framework**: Spring Boot 3.5.6
- **Build**: Maven 3.6+

### 6.2 Spring Ecosystem
- **Spring Web**: RESTful endpoints
- **Spring Security**: OAuth2 client (Google authentication)
- **Spring DevTools**: Hot reload for development
- **Spring Actuator**: Health checks, metrics
- **Thymeleaf**: Server-side templating

### 6.3 Embabel Agent Framework
- **embabel-agent-starter-mcpserver**: MCP integration
- **embabel-agent-starter-openai**: OpenAI LLM provider
- **embabel-agent-test**: Testing utilities
- Version: 0.1.4-SNAPSHOT (active development)

### 6.4 External Services
- **LLMs**: GPT-4.1 (planner), GPT-4.1-mini (researcher)
- **Embeddings**: jimclark106/all-minilm:23M-F16 (Docker Model Runner)
- **MCP Tools**: Docker Desktop MCP Gateway (port 9011)
- **Observability**: Zipkin (distributed tracing, port 9411)

### 6.5 Frontend
- **htmx 2.0.5**: Dynamic interactions without JavaScript framework
- **CSS**: Custom theming (embabel-common-dark.css, project.css)
- **No build step**: Direct HTML/CSS/JS serving

### 6.6 DevOps
- **Containerization**: Docker + Docker Compose
- **CI/CD**: GitHub Actions
- **Port strategy**: 8747 (app), 9011 (MCP), 9411 (Zipkin)

---

## 7. Design Decisions & Tradeoffs

### 7.1 Kotlin over Java
**Decision**: Use Kotlin for conciseness and null-safety.

**Benefits**:
- **Concise**: Data classes, smart casts, extension functions
- **Null-safe**: Compile-time null checking
- **Interop**: Seamless Spring Boot integration

**Tradeoffs**:
- **Team learning curve**: If team knows Java but not Kotlin
- **Tooling maturity**: IntelliJ IDEA required for best experience

### 7.2 Synchronous MCP Clients
**Decision**: Use `McpSyncClient` vs. async clients.

**Benefits**:
- **Simplicity**: No async/await complexity in agent logic
- **Framework fit**: Embabel actions are synchronous by design

**Tradeoffs**:
- **Blocking**: Thread blocked during tool calls (mitigated by parallel execution)

### 7.3 HTML Output Format
**Decision**: Generate HTML strings from LLM instead of structured data + rendering.

**Benefits**:
- **Flexibility**: LLM controls formatting directly
- **Rich output**: Headings, lists, embedded images
- **Simplicity**: No complex template logic

**Tradeoffs**:
- **Validation burden**: Must check image URLs, sanitize HTML
- **Consistency**: LLM may vary formatting between runs

### 7.4 Parallel Research with Cheaper LLM
**Decision**: Use GPT-4.1-mini for parallel POI research instead of GPT-4.1.

**Benefits**:
- **Cost efficiency**: ~90% cheaper than GPT-4.1
- **Speed**: More concurrency budget with cheaper model
- **Good enough**: Research tasks don't need strongest model

**Tradeoffs**:
- **Quality variance**: Mini model may miss nuances
- **Mitigation**: Strategic planner (GPT-4.1) synthesizes research

### 7.5 Docker Desktop for MCP
**Decision**: Use Docker Desktop's Model Runner and MCP Gateway.

**Benefits**:
- **Integrated**: Single platform for models and tools
- **Sandboxing**: MCP tools run isolated in containers
- **Secrets management**: Docker secrets for API keys

**Tradeoffs**:
- **Platform lock-in**: Requires Docker Desktop (not open Docker Engine)
- **Linux support**: Model Runner GUI not yet available on Linux

### 7.6 Spring Boot + htmx over React/Vue
**Decision**: Server-side rendering with progressive enhancement.

**Benefits**:
- **Simplicity**: No webpack, npm, or frontend build pipeline
- **Performance**: Minimal JavaScript sent to client
- **SSR benefits**: SEO-friendly, works without JS

**Tradeoffs**:
- **Interactivity limits**: Complex UIs harder than with React
- **Developer mindset**: Different from SPA paradigm

### 7.7 Security Toggle
**Decision**: `embabel.security.enabled=false` by default.

**Benefits**:
- **Developer experience**: Easy local testing without OAuth setup
- **Demo-friendly**: Quick starts for showcasing

**Tradeoffs**:
- **Production risk**: Must remember to enable for deployment
- **Mitigation**: Clear documentation and environment-specific configs

---

## 8. Key Patterns for Scala 3 Translation

### 8.1 Map Kotlin → Scala 3 Concepts

| Kotlin Pattern | Scala 3 Equivalent | Notes |
|----------------|-------------------|-------|
| `data class` | `case class` | Immutable by default in both |
| `sealed interface` | `sealed trait` | Exhaustive pattern matching |
| `object` (singleton) | `object` | Same syntax! |
| `fun` | `def` | Function definitions |
| `val` / `var` | `val` / `var` | Same semantics |
| `?.` (safe call) | `.map()` on `Option` | Or use `?` with better-monadic-for |
| `listOf()` | `List()` | Scala's `List` is immutable |
| Coroutines | Cats Effect `IO` / FS2 | Functional effect system |
| Jackson annotations | Circe / json4s | Functional JSON libraries |
| Spring annotations | Pure functions + Cats Effect `Resource` | FP approach to DI |

### 8.2 Critical Patterns to Preserve

1. **Blackboard pattern**: Implement as Reader monad or tagless final
2. **Action composition**: Use free monads or Cats Effect `IO` composition
3. **Parallel execution**: Use `Parallel[F]` typeclass from Cats
4. **Domain-driven design**: Keep rich domain model with behavior
5. **Type safety**: Leverage Scala 3's even stronger type system (union types, opaque types)

### 8.3 Recommended Scala 3 Stack

**Based on tripper patterns**:
- **Effect system**: Cats Effect 3 (for IO, parallelism, resource safety)
- **Concurrency**: FS2 (streams) or built-in CE3 primitives
- **HTTP**: Http4s (functional, composable)
- **JSON**: Circe (type-safe, automatic derivation)
- **Configuration**: PureConfig (type-safe HOCON/YAML)
- **DI approach**: Pure functions + `Resource` management (no Spring)

---

## 9. Key Takeaways for llm4s and workflows4s Integration

### 9.1 From workflows4s Perspective
Tripper demonstrates a **workflow-as-actions** pattern:
- Each `@Action` is a workflow step
- Dependencies between actions define workflow graph
- Framework handles scheduling and state management

**Translation strategy**: Use workflows4s to model the step sequence explicitly.

### 9.2 From llm4s Perspective
Tripper shows how to:
- **Compose LLM calls** with structured output (typed responses)
- **Inject domain context** via `PromptContributor` trait
- **Manage personas** for consistent LLM behavior
- **Handle tool use** through MCP integration
- **Parallelize** LLM calls for performance

**Translation strategy**: Use llm4s for type-safe LLM interactions, maintain domain-driven prompt construction.

### 9.3 Architectural Principles to Carry Forward

1. **Domain model is central**: Not a CRUD app; domain objects drive behavior
2. **Actions are pure**: Take inputs, return outputs, no hidden side effects
3. **Parallelism is explicit**: Use parallel constructs for independent work
4. **Configuration over code**: Externalize model choices, personas, limits
5. **Type safety everywhere**: Use compiler to enforce invariants
6. **Functional pipelines**: Compose transformations for data processing

---

## 10. Questions for Deeper Investigation

As you build your Scala 3 application, consider:

1. **How does workflows4s model conditional branching?** (Tripper uses simple confirmation action)
2. **Does llm4s support streaming responses?** (Tripper uses synchronous calls)
3. **What's the workflows4s equivalent of the blackboard pattern?**
4. **Can workflows4s handle parallel execution of workflow steps?**
5. **How do you externalize LLM configuration in llm4s?** (Personas, model selection)
6. **Does llm4s integrate with MCP servers, or do you need custom integration?**
7. **What's the testing story for workflows4s + llm4s integration?**

---

## Appendices

### A. Full Agent Workflow Visualization

```mermaid
graph TD
    A[User Input: TravelBrief + Travelers] --> B[confirmExpensiveOperation]
    B --> C[findPointsOfInterest]
    C --> D[researchPointsOfInterest]
    D --> E[proposeTravelPlan]
    E --> F[findPlacesToSleep]
    F --> G[postProcessHtml]
    G --> H[Output: TravelPlan]
    
    C -.LLM: gpt-4.1.-> C
    D -.Parallel LLM: gpt-4.1-mini.-> D
    E -.LLM: gpt-4.1.-> E
    F -.Parallel MCP: Airbnb.-> F
    
    style D fill:#e1f5ff
    style F fill:#e1f5ff
```

### B. Key Files Reference

| File | Purpose | Lines |
|------|---------|-------|
| `TripperAgent.kt` | Core workflow orchestration | 318 |
| `domain.kt` | Domain model definitions | 172 |
| `JourneyHtmxController.kt` | Web endpoints | 121 |
| `ToolsConfig.kt` | MCP tool configuration | 35 |
| `application.yml` | App configuration | 74 |
| `compose.yaml` | Docker orchestration | 57 |

### C. External Dependencies

**Embabel Framework**:
- `embabel-agent-starter-mcpserver`: MCP client integration
- `embabel-agent-starter-openai`: OpenAI provider
- `embabel-agent-test`: Testing utilities

**MCP Tools** (Docker containers):
- `brave`: Web search
- `wikipedia-mcp`: Encyclopedia
- `puppeteer`: Browser automation
- `openbnb-airbnb`: Accommodation search
- `google-maps`: Mapping and routing

---

## Conclusion

Tripper exemplifies **domain-driven agentic AI**: a rich domain model orchestrates LLM calls and external tools to achieve complex goals. The architecture is:

- **Modular**: Clear boundaries between agent logic, web layer, and infrastructure
- **Composable**: Actions compose into workflows; personas and tools compose into capabilities
- **Type-safe**: Kotlin's type system + framework validation prevent many errors
- **Configurable**: YAML configs for models, personas, and resource limits
- **Parallel-capable**: Explicit concurrency for performance and cost efficiency

For your **Scala 3 application** using llm4s and workflows4s, prioritize:
1. Maintaining the domain-driven design
2. Implementing the blackboard pattern (or equivalent state management)
3. Preserving action composition and dependency resolution
4. Achieving type-safe LLM interactions
5. Enabling parallel execution where beneficial

This architecture scales from simple demos to production-grade agents by keeping concerns separated and leveraging functional programming principles.
