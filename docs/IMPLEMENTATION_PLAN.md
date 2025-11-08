# llm4s-tripper: Detailed Implementation Plan

## Executive Summary

This document provides a comprehensive, ordered implementation plan for building the llm4s-tripper travel planning agent. Tasks are organized by dependency order with detailed prerequisites, success criteria, and complexity estimates.

**Key Principles**:
- Tasks ordered by dependencies - later tasks require earlier ones
- Each task documents: Prerequisites, Dependencies, Description, Success Criteria, Files
- Estimated complexity: Low (1-2 days), Medium (2-4 days), High (4-7 days)
- Implementation follows functional programming principles throughout

---

## Phase 0: Foundation Setup ✅ COMPLETED

### Task 0.1: Project Scaffolding ✅
- Build configuration with all dependencies
- Domain models: TravelBrief, Traveler, PointOfInterest, TravelPlan
- Configuration structure: TripperConfig
- Test infrastructure

---

## Phase 1: Configuration & Infrastructure

### Task 1.1: Complete Configuration System
**Complexity**: Medium | **Time**: 2-3 days | **Priority**: CRITICAL

**Prerequisites**: PureConfig in build.sbt ✅, TripperConfig skeleton ✅

**What to Implement**:
1. Extend `TripperConfig.scala` with conversion methods:
   - `LLMRoleConfig.toCompletionOptions: CompletionOptions`
   - `LLMRoleConfig.toLLMModelEnv: String`
   - `PersonaConfig.toSystemMessage: String`
2. Create `ConfigLoader.scala` with `load: IO[TripperConfig]`
3. Create `application.conf` with complete configuration structure
4. Add validation and error handling

**Success Criteria**:
- Config loads from application.conf without errors
- Type-safe access to all configuration values
- Environment variables override file values
- Clear error messages for invalid config

**Files**: ConfigLoader.scala, application.conf, reference.conf, tests

---

### Task 1.2: LLM Client Factory
**Complexity**: Medium | **Time**: 1-2 days | **Priority**: CRITICAL

**Prerequisites**: Task 1.1 ✅, llm4s dependency ✅

**What to Implement**:
1. `LLMClientFactory.scala`:
   - `createClient(roleConfig: LLMRoleConfig): IO[LLMClient]`
   - `createPlannerClient`, `createResearcherClient`
   - `buildConversation(persona, messages)`
2. `ConfiguredClients` class holding pre-configured clients and options

**Success Criteria**:
- Clients created successfully for both roles
- Conversations built with proper persona system messages
- Configuration errors handled gracefully

**Files**: LLMClientFactory.scala, ConfiguredClients.scala, tests

---

### Task 1.3: Logging Infrastructure
**Complexity**: Low | **Time**: 0.5-1 day | **Priority**: HIGH

**Prerequisites**: Logback in build.sbt ✅

**What to Implement**:
1. Configure `logback.xml` with appropriate levels and patterns
2. Create `Logger` wrapper using log4cats
3. Support structured logging with context

**Files**: logback.xml, Logger.scala

---

## Phase 2: Workflow Foundation

### Task 2.1: Workflow Context Definition
**Complexity**: High | **Time**: 3-4 days | **Priority**: CRITICAL

**Prerequisites**: Domain models ✅, workflows4s API knowledge ✅

**What to Implement**:
1. `TravelPlanningWorkflowContext` object extending WorkflowContext
2. Comprehensive `State` case class with all workflow data
3. Sealed trait `Event` with all events:
   - UserConfirmed, POIsDiscovered, AllPOIsResearched
   - PlanProposed, AccommodationsFound, PlanFinalized, ErrorOccurred
4. State transition documentation

**Success Criteria**:
- WorkflowContext compiles with workflows4s types
- State comprehensive enough for all workflow steps
- Events cover all state transitions
- Type aliases (WIO, Initial) available

**Files**: TravelPlanningWorkflowContext.scala, state-transitions.md, tests

---

### Task 2.2: Workflow Runtime Setup
**Complexity**: Medium | **Time**: 2-3 days | **Priority**: CRITICAL

**Prerequisites**: Task 2.1 ✅

**What to Implement**:
1. `WorkflowRuntimeFactory` for creating runtimes
2. `WorkflowInstanceManager` for instance lifecycle
3. Support for InMemoryRuntime and InMemorySyncRuntime

**Success Criteria**:
- Can create and execute test workflow
- Event sourcing works (replay produces same state)
- Proper instance lifecycle management

**Files**: WorkflowRuntimeFactory.scala, WorkflowInstanceManager.scala, tests

---

## Phase 3: Core Workflow Steps

### Task 3.1: User Confirmation Step
**Complexity**: Low | **Time**: 1-2 days | **Priority**: HIGH

**Dependencies**: Tasks 2.1, 2.2

**What to Implement**:
1. Define `ConfirmationSignal` using SignalDef
2. Implement step with `WIO.handleSignal`
3. Conditional confirmation logic (skip when not needed)
4. Timeout handling

**Success Criteria**:
- Step waits for user signal correctly
- Produces UserConfirmed event
- Timeout works
- Can be skipped conditionally

**Files**: ConfirmationStep.scala, tests

---

### Task 3.2: POI Discovery Step
**Complexity**: High | **Time**: 3-4 days | **Priority**: CRITICAL

**Dependencies**: Tasks 1.1, 1.2, 2.1, 2.2

**What to Implement**:
1. Implement using `WIO.runIO`
2. Build prompt with persona + context (travel brief, travelers)
3. Call planner LLM with structured output
4. Parse to `List[PointOfInterest]`
5. Generate `POIsDiscovered` event
6. Error handling with retries

**Success Criteria**:
- Calls planner LLM successfully
- Returns 8-12 relevant POIs
- POIs match traveler preferences
- Errors handled with retries
- Event generated and state updated

**Files**: POIDiscoveryStep.scala, POIDiscoveryPrompt.scala, tests

---

### Task 3.3: POI Research Step (Parallel)
**Complexity**: High | **Time**: 4-5 days | **Priority**: CRITICAL

**Dependencies**: Tasks 1.1, 1.2, 2.1, 2.2, 3.2

**What to Implement**:
1. Implement using `WIO.runIO` with Cats Effect parallel execution
2. Create `Semaphore[IO](12)` for concurrency control
3. Use `parTraverse` over POIs:
   - Acquire semaphore permit
   - Build research prompt
   - Call researcher LLM
   - Parse to `ResearchedPointOfInterest`
4. Generate `AllPOIsResearched` event
5. Timeout handling per research call

**Success Criteria**:
- All POIs researched in parallel (max 12 concurrent)
- Significantly faster than sequential
- Semaphore limits concurrency correctly
- Individual failures don't crash step
- Event contains all results

**Files**: POIResearchStep.scala, POIResearchPrompt.scala, tests

---

### Task 3.4: Travel Plan Generation Step
**Complexity**: High | **Time**: 3-4 days | **Priority**: CRITICAL

**Dependencies**: Tasks 1.1, 1.2, 2.1, 2.2, 3.2, 3.3

**What to Implement**:
1. Implement using `WIO.runIO`
2. Build comprehensive prompt with all researched POIs
3. Request structured output: Days with Activities
4. Call planner LLM with higher token limit
5. Parse to `ProposedTravelPlan`
6. Validate plan structure and content
7. Generate `PlanProposed` event

**Success Criteria**:
- Plan covers all travel dates
- Activities distributed reasonably
- Plan incorporates research findings
- Geographic routing is logical
- Validation catches malformed plans

**Files**: TravelPlanGenerationStep.scala, PlanGenerationPrompt.scala, PlanValidator.scala, tests

---

### Task 3.5: Accommodation Discovery Step
**Complexity**: Medium | **Time**: 2-3 days | **Priority**: HIGH

**Dependencies**: Tasks 1.1, 2.1, 2.2, 3.4

**What to Implement**:
1. Implement using `WIO.runIO`
2. Phase 1: Mock accommodation provider
3. Phase 2: MCP Airbnb integration (after Task 4.2)
4. Parallel search for multiple locations
5. Generate `AccommodationsFound` event

**Success Criteria**:
- Mock implementation produces realistic data
- Parallel search works
- Graceful degradation when unavailable
- Event generated and state updated

**Files**: AccommodationDiscoveryStep.scala, MockAccommodationProvider.scala, tests

---

### Task 3.6: Plan Finalization Step
**Complexity**: Medium | **Time**: 2-3 days | **Priority**: HIGH

**Dependencies**: Tasks 2.1, 2.2, 3.4, 3.5

**What to Implement**:
1. Implement using `WIO.runIO`
2. Combine proposedPlan + accommodations
3. Generate formatted output (text, later HTML)
4. Add metadata (timestamp, config)
5. Generate `PlanFinalized` event

**Success Criteria**:
- Final plan combines all outputs
- Output well-formatted
- All metadata included
- State marks workflow complete

**Files**: PlanFinalizationStep.scala, OutputFormatter.scala, tests

---

### Task 3.7: Complete Workflow Composition
**Complexity**: Medium | **Time**: 2-3 days | **Priority**: CRITICAL

**Dependencies**: Tasks 2.1, 2.2, 3.1-3.6

**What to Implement**:
1. Create `TravelPlanningWorkflow.scala`
2. Compose all steps: `confirmOperation >>> findPOIs >>> researchPOIs >>> generatePlan >>> findAccommodations >>> finalizePlan`
3. Add workflow-level error handling
4. Add monitoring and metrics

**Success Criteria**:
- Complete workflow compiles
- All steps execute in order
- State flows correctly
- Events generated at each step
- End-to-end tests pass

**Files**: TravelPlanningWorkflow.scala, WorkflowFactory.scala, E2E tests

---

## Phase 4: Tool Integration (MCP)

### Task 4.1: MCP Client Implementation
**Complexity**: High | **Time**: 4-5 days | **Priority**: MEDIUM

**Prerequisites**: http4s client ✅, MCP protocol knowledge ✅

**What to Implement**:
1. MCP data models: MCPTool, MCPToolInvocation, MCPToolResult, MCPContent
2. `MCPClient` with methods:
   - `listTools: IO[List[MCPTool]]`
   - `invokeTool(name, args): IO[MCPToolResult]`
3. Error handling, retries, timeout
4. MCPConfig for configuration

**Success Criteria**:
- Connects to MCP server in Docker
- Lists available tools
- Invokes tools successfully
- Errors handled gracefully

**Files**: MCPModels.scala, MCPClient.scala, tests

---

### Task 4.2: MCP Tool Adapter
**Complexity**: High | **Time**: 3-4 days | **Priority**: MEDIUM

**Prerequisites**: Task 4.1 ✅, llm4s tool system knowledge ✅

**What to Implement**:
1. `MCPToolAdapter` to convert MCP tools to llm4s ToolFunction
2. Schema conversion: MCP JSON Schema → llm4s SchemaDefinition
3. Execution bridge: route llm4s tool calls to MCP server
4. Support for async execution with IO

**Success Criteria**:
- MCP tools work as llm4s ToolFunction
- Schema conversion handles common types
- Tool execution successful
- Errors mapped correctly

**Files**: MCPToolAdapter.scala, tests

---

### Task 4.3: MCP Tool Registry
**Complexity**: Medium | **Time**: 2-3 days | **Priority**: MEDIUM

**Prerequisites**: Tasks 4.1, 4.2 ✅

**What to Implement**:
1. `MCPToolRegistry` for managing MCP-backed tools
2. Tool discovery on startup
3. Selective tool loading by name
4. Integration with llm4s CompletionOptions

**Success Criteria**:
- Loads tools from MCP server
- Can filter to specific tools
- Tools available in CompletionOptions
- Tool permissions enforced

**Files**: MCPToolRegistry.scala, tests

---

### Task 4.4: Integrate MCP Tools with POI Research
**Complexity**: Medium | **Time**: 2-3 days | **Priority**: MEDIUM

**Dependencies**: Tasks 3.3, 4.1, 4.2, 4.3 ✅

**What to Implement**:
1. Update POI research step to include MCP tools
2. Add tools: brave_web_search, fetch, wikipedia, google_maps
3. Handle tool calls from LLM
4. Process tool results and send back to LLM

**Success Criteria**:
- LLM can call MCP tools during research
- Tool results incorporated into research
- Research quality improved with real data

**Files**: Update POIResearchStep.scala, integration tests

---

### Task 4.5: Integrate MCP Tools with Accommodation
**Complexity**: Medium | **Time**: 2-3 days | **Priority**: LOW

**Dependencies**: Tasks 3.5, 4.3 ✅

**What to Implement**:
1. Replace mock accommodation provider with MCP Airbnb tool
2. Handle Airbnb API integration
3. Parse Airbnb results to Stay objects

**Success Criteria**:
- Real Airbnb data retrieved
- Results parsed correctly
- Graceful fallback to mock if unavailable

**Files**: Update AccommodationDiscoveryStep.scala

---

## Phase 5: Application Interface

### Task 5.1: CLI Interface
**Complexity**: Low | **Time**: 1-2 days | **Priority**: HIGH

**Prerequisites**: Task 3.7 complete ✅

**What to Implement**:
1. Command-line interface for running workflows
2. Accept input: travel brief, travelers (JSON or flags)
3. Display progress and results
4. Handle errors gracefully

**Success Criteria**:
- Can start workflow from CLI
- Progress displayed clearly
- Results saved to file
- User-friendly error messages

**Files**: CLI.scala, Main.scala updates

---

### Task 5.2: HTTP API (Optional)
**Complexity**: Medium | **Time**: 3-4 days | **Priority**: LOW

**Prerequisites**: Task 3.7 complete ✅, http4s server ✅

**What to Implement**:
1. REST API using http4s
2. Endpoints: POST /plan, GET /plan/:id, GET /plan/:id/status
3. SSE for progress updates
4. CORS support

**Success Criteria**:
- Can trigger workflows via HTTP
- Status polling works
- SSE delivers progress updates
- API documented with OpenAPI

**Files**: HttpServer.scala, routes/, tests

---

## Phase 6: Quality & Polish

### Task 6.1: Comprehensive Testing
**Complexity**: High | **Time**: 5-7 days | **Priority**: HIGH

**Prerequisites**: All core features complete

**What to Implement**:
1. Unit tests for all components (>80% coverage)
2. Integration tests for workflow steps
3. End-to-end tests for complete workflows
4. Property-based tests for domain logic
5. Performance tests for parallel execution

**Success Criteria**:
- All tests pass consistently
- Code coverage >80%
- No flaky tests
- Performance benchmarks met

**Files**: Comprehensive test suite

---

### Task 6.2: HTML Output with Images
**Complexity**: Medium | **Time**: 2-3 days | **Priority**: MEDIUM

**Prerequisites**: Task 3.6 complete ✅

**What to Implement**:
1. HTML template system (using scalatags or similar)
2. CSS styling for travel plans
3. Image URL validation (async)
4. Embed images in output
5. Google Maps links

**Success Criteria**:
- Beautiful HTML output
- No broken images
- Maps links work
- Responsive design

**Files**: HtmlGenerator.scala, ImageChecker.scala, CSS files

---

### Task 6.3: Error Recovery & Resilience
**Complexity**: Medium | **Time**: 2-3 days | **Priority**: HIGH

**Prerequisites**: Task 3.7 complete ✅

**What to Implement**:
1. Retry strategies for LLM failures
2. Circuit breaker for MCP services
3. Graceful degradation (continue without tools)
4. Workflow recovery from failures

**Success Criteria**:
- Transient failures recovered automatically
- Persistent failures handled gracefully
- Workflow can resume after restart
- Clear error reporting

**Files**: RetryPolicy.scala, CircuitBreaker.scala, error handling

---

### Task 6.4: Observability & Monitoring
**Complexity**: Medium | **Time**: 2-3 days | **Priority**: MEDIUM

**Prerequisites**: Task 1.3 complete ✅

**What to Implement**:
1. Structured logging throughout
2. Metrics: latency, token usage, costs
3. Tracing (optional: OpenTelemetry)
4. Health checks
5. Dashboard queries (Grafana/Prometheus)

**Success Criteria**:
- All operations logged with context
- Metrics collectible
- Can trace request through workflow
- Health endpoint works

**Files**: Metrics.scala, observability config

---

### Task 6.5: Documentation
**Complexity**: Low | **Time**: 2-3 days | **Priority**: HIGH

**Prerequisites**: All features complete

**What to Implement**:
1. Update README with features, setup, usage
2. API documentation
3. Configuration guide
4. Architecture documentation
5. Deployment guide
6. Contributing guidelines

**Success Criteria**:
- New users can set up and run
- Configuration options documented
- Architecture clear
- Examples provided

**Files**: README.md, docs/, API docs

---

## Dependency Graph Summary

```
Phase 0 (Done) → Phase 1 → Phase 2 → Phase 3 → Phase 5 → Phase 6
                    ↓
                 Phase 4 (parallel) → integrate with Phase 3
```

**Critical Path**: 0 → 1.1 → 1.2 → 2.1 → 2.2 → 3.2 → 3.3 → 3.4 → 3.5 → 3.6 → 3.7 → 5.1 → 6.1

**Parallel Tracks**:
- Phase 4 (MCP) can develop alongside Phase 3, integrate later
- Phase 5.2 (HTTP API) can develop after 3.7
- Phase 6 tasks can start after their specific prerequisites

---

## Implementation Notes

### Best Practices Throughout

1. **Functional Programming**:
   - Pure functions for domain logic
   - Immutable data structures
   - Explicit types, no inference shortcuts
   - No isInstanceOf/asInstanceOf, no Any type

2. **Error Handling**:
   - Use Either for expected errors
   - Use IO for effects
   - Validate at boundaries
   - Fail fast with clear messages

3. **Testing**:
   - Test each component in isolation
   - Mock external dependencies
   - Integration tests for workflows
   - Property-based tests for domain logic

4. **Code Organization**:
   - Feature-based package structure
   - Clear separation of concerns
   - Keep files focused and cohesive

5. **Performance**:
   - Use parallel execution where appropriate
   - Set reasonable timeouts
   - Monitor token usage and costs
   - Cache when sensible

---

## Estimated Timeline

**Minimum Viable Product (MVP)**:
- Phase 1: 4-6 days
- Phase 2: 5-7 days  
- Phase 3 (without MCP): 15-20 days
- Phase 5.1 (CLI): 1-2 days
- Basic testing: 3-5 days
**Total MVP**: ~5-8 weeks

**Complete Implementation** (with MCP, HTTP API, polish):
- Add Phase 4: +10-15 days
- Add Phase 5.2: +3-4 days
- Add Phase 6: +10-15 days
**Total Complete**: ~10-15 weeks

**Recommended Approach**: Build MVP first, validate with users, then add MCP and polish.

---

## Risk Mitigation

**Risk 1: LLM quality/reliability**
- Mitigation: Extensive prompt engineering, validation, fallbacks
- Test with multiple prompts and models

**Risk 2: MCP server availability**
- Mitigation: Mock providers, graceful degradation
- Don't block MVP on MCP

**Risk 3: Workflow complexity**
- Mitigation: Build incrementally, test each step
- Simple test workflows first

**Risk 4: Performance (LLM latency)**
- Mitigation: Parallel execution, streaming where possible
- Set user expectations on timing

**Risk 5: Token costs**
- Mitigation: Token limits in config, monitoring
- User confirmation for expensive operations

---

## Success Metrics

**Functional**:
- ✅ Complete workflow generates valid travel plan
- ✅ All steps produce correct events and state updates
- ✅ Parallel execution works efficiently
- ✅ Error handling prevents crashes

**Quality**:
- ✅ Test coverage >80%
- ✅ No compiler warnings
- ✅ All tests pass consistently
- ✅ Code follows FP principles

**Performance**:
- ✅ POI research <30s for 12 POIs
- ✅ Complete workflow <2 minutes
- ✅ Concurrent operations don't exceed limits

**User Experience**:
- ✅ Clear progress indicators
- ✅ Quality travel plans generated
- ✅ Errors explained clearly
- ✅ Easy to configure and run
