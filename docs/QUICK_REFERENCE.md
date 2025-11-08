# llm4s-tripper: Quick Reference Guide

## Task Dependencies at a Glance

### Foundation (Required First)
```
Task 1.1: Configuration System (CRITICAL)
  └─> Task 1.2: LLM Client Factory (CRITICAL)
        └─> Task 2.1: Workflow Context (CRITICAL)
              └─> Task 2.2: Workflow Runtime (CRITICAL)
                    └─> All Phase 3 Tasks
```

### Core Workflow Steps (Sequential Dependencies)
```
Task 3.1: User Confirmation ────────────────┐
Task 3.2: POI Discovery ───────────────┐    │
  └─> Task 3.3: POI Research (Parallel)│    │
        └─> Task 3.4: Plan Generation  │    │
              └─> Task 3.5: Accommodations  │
                    └─> Task 3.6: Finalization
                          └─> Task 3.7: Workflow Composition ◄──┘
```

### Tool Integration (Can Develop in Parallel)
```
Task 4.1: MCP Client ────────────┐
  └─> Task 4.2: MCP Tool Adapter │
        └─> Task 4.3: MCP Registry
              ├─> Task 4.4: Integrate with POI Research (needs Task 3.3)
              └─> Task 4.5: Integrate with Accommodations (needs Task 3.5)
```

---

## Critical Path (Minimum Order)

For **MVP without MCP**:
1. Task 1.1 (Config)
2. Task 1.2 (LLM Factory)
3. Task 2.1 (Workflow Context)
4. Task 2.2 (Workflow Runtime)
5. Task 3.2 (POI Discovery)
6. Task 3.3 (POI Research)
7. Task 3.4 (Plan Generation)
8. Task 3.5 (Accommodations - mock)
9. Task 3.6 (Finalization)
10. Task 3.7 (Composition)
11. Task 5.1 (CLI)

**Estimated**: 5-8 weeks

---

## Phase Overview

### Phase 1: Configuration & Infrastructure (4-6 days)
- **What**: Type-safe config, LLM clients, logging
- **Why First**: Everything else depends on these
- **Key Deliverables**: Working config system, LLM client factory

### Phase 2: Workflow Foundation (5-7 days)
- **What**: WorkflowContext, State, Events, Runtime
- **Why Second**: Workflow structure must exist before steps
- **Key Deliverables**: State machine, event types, runtime factory

### Phase 3: Core Workflow Steps (15-20 days)
- **What**: All business logic - discovery, research, planning
- **Why Third**: Implements actual travel planning
- **Key Deliverables**: Complete working workflow

### Phase 4: Tool Integration (10-15 days - PARALLEL)
- **What**: MCP client and adapter for external tools
- **Why Parallel**: Can build alongside Phase 3, integrate later
- **Key Deliverables**: MCP tools working with llm4s

### Phase 5: Application Interface (4-6 days)
- **What**: CLI and optional HTTP API
- **Why After Core**: Need working workflow first
- **Key Deliverables**: User-facing interfaces

### Phase 6: Quality & Polish (10-15 days)
- **What**: Tests, HTML output, observability, docs
- **Why Last**: Polish working system
- **Key Deliverables**: Production-ready application

---

## What Can Be Done in Parallel?

### Early Parallel Tracks
- **Track A**: Phase 1 → Phase 2 → Phase 3 (critical path)
- **Track B**: Phase 4 (MCP) - can start anytime, integrate with Phase 3 later
- **Track C**: Task 1.3 (Logging) - independent, low priority

### Late Parallel Tracks (after Phase 3)
- **Track D**: Phase 5.2 (HTTP API) - after Task 3.7
- **Track E**: Phase 6 tasks - after their specific prerequisites

### Cannot Parallelize
- Phase 1 → Phase 2 → Phase 3 core steps (strict dependency chain)
- Task 3.2 → 3.3 → 3.4 → 3.5 → 3.6 → 3.7 (sequential workflow steps)

---

## Key Decision Points

### Decision 1: MVP Scope
**Question**: Include MCP in MVP?
- **Option A (Recommended)**: MVP without MCP (5-8 weeks)
  - Use mock tools for research and accommodations
  - Add MCP later (adds 2-3 weeks)
- **Option B**: MVP with MCP (8-11 weeks)
  - Real tool integration from start
  - More complex, more delays possible

**Recommendation**: Option A - validate core workflow first

### Decision 2: Interface Priority
**Question**: CLI only or also HTTP API?
- **Option A (Recommended)**: CLI first (adds 1-2 days to MVP)
  - Simplest interface
  - Perfect for testing and local use
- **Option B**: HTTP API (adds 3-4 days to MVP)
  - Better for web/mobile clients
  - More complex

**Recommendation**: Option A - CLI sufficient for MVP

### Decision 3: HTML Output Priority
**Question**: When to implement rich HTML output?
- **Option A (Recommended)**: Plain text in MVP, HTML in Phase 6 (adds 0 days to MVP)
  - Faster MVP delivery
  - Polish later
- **Option B**: HTML from start (adds 2-3 days to MVP)
  - Better user experience immediately

**Recommendation**: Option A - text output sufficient for validation

---

## Prerequisites Checklist

### Before Starting Each Phase

**Phase 1**:
- ✅ PureConfig dependency
- ✅ llm4s dependency
- ✅ Domain models
- ✅ OpenAI API key

**Phase 2**:
- ✅ Phase 1 complete
- ✅ workflows4s dependency
- ✅ Understand WorkflowContext pattern
- ✅ Understand event sourcing

**Phase 3**:
- ✅ Phase 1 complete (LLM clients)
- ✅ Phase 2 complete (workflow foundation)
- ✅ Understand structured LLM output
- ✅ Understand parallel execution (Cats Effect)

**Phase 4**:
- ✅ http4s client dependency
- ✅ MCP server running in Docker
- ✅ Understand MCP protocol
- ✅ Understand llm4s tool system

**Phase 5**:
- ✅ Phase 3 complete (working workflow)
- ✅ For HTTP API: http4s server knowledge

**Phase 6**:
- ✅ All features complete
- ✅ Test infrastructure
- ✅ Monitoring tools (optional)

---

## Common Patterns Used

### Pattern 1: Configuration to Client
```scala
config.llm.planner  // LLMRoleConfig
  .toLLMModelEnv    // "openai/gpt-4o"
  → LLM.client()    // LLMClient
```

### Pattern 2: Persona to Conversation
```scala
config.personas.researcher  // PersonaConfig
  .toSystemMessage          // String (system prompt)
  → Conversation(SystemMessage(...), UserMessage(...))
```

### Pattern 3: Workflow Step Structure
```scala
val step: WIO[State, Nothing, State] = WIO
  .runIO[State] { state =>
    // Extract data from state
    // Do IO operations
    IO.pure(SomeEvent(...))
  }
  .handleEvent { (state, event) =>
    // Update state with event
    state.copy(field = event.data)
  }
  .named("Step Name")
```

### Pattern 4: Parallel Execution
```scala
for {
  semaphore <- Semaphore[IO](maxConcurrency)
  results <- items.parTraverse { item =>
    semaphore.permit.use { _ =>
      processItem(item)
    }
  }
} yield AllProcessed(results)
```

### Pattern 5: Workflow Composition
```scala
val workflow: WIO.Initial = 
  step1 >>> step2 >>> step3 >>> step4
```

---

## Critical Code Locations

### Configuration
- `src/main/scala/io/github/llm4s/tripper/config/TripperConfig.scala`
- `src/main/resources/application.conf`

### Domain Models
- `src/main/scala/io/github/llm4s/tripper/domain/`

### Workflow
- `src/main/scala/io/github/llm4s/tripper/workflow/TravelPlanningWorkflowContext.scala`
- `src/main/scala/io/github/llm4s/tripper/workflow/steps/`

### LLM Integration
- `src/main/scala/io/github/llm4s/tripper/llm/LLMClientFactory.scala`
- `src/main/scala/io/github/llm4s/tripper/llm/prompts/`

### MCP Integration
- `src/main/scala/io/github/llm4s/tripper/mcp/`

---

## Testing Strategy per Phase

### Phase 1-2: Foundation
- **Unit tests**: Config loading, client creation, state transitions
- **Property tests**: State invariants
- **Mock**: LLM clients

### Phase 3: Workflow Steps
- **Unit tests**: Each step with mocked LLM
- **Integration tests**: Steps with real LLM (expensive)
- **E2E tests**: Complete workflow
- **Performance tests**: Parallel execution timing

### Phase 4: MCP
- **Unit tests**: MCP client with mock HTTP
- **Integration tests**: Real MCP server
- **Mock**: MCP server for CI/CD

### Phase 5-6: Interface & Polish
- **Unit tests**: Route handlers, formatters
- **Integration tests**: HTTP endpoints
- **Manual tests**: User experience

---

## Resource Requirements

### Development Environment
- **JDK**: 21+
- **sbt**: 1.10.7+
- **RAM**: 4GB+ (for LLM client and Scala compilation)
- **Disk**: 2GB+ for dependencies

### External Services
- **OpenAI API**: Required (key in env var)
- **Docker**: Required for MCP (Phase 4 only)
- **MCP Gateway**: Port 9011 (Phase 4 only)

### API Costs (Estimated per Workflow Run)
- **POI Discovery**: ~$0.01-0.02 (1 call, gpt-4o)
- **POI Research**: ~$0.02-0.04 (12 calls, gpt-4o-mini)
- **Plan Generation**: ~$0.02-0.04 (1 call, gpt-4o)
- **Total per run**: ~$0.05-0.10

### Development Time (1 developer)
- **MVP**: 5-8 weeks
- **Complete**: 10-15 weeks
- **With team of 2-3**: Can parallelize tracks, reduce by 30-40%

---

## Success Indicators per Phase

### Phase 1 ✅
- Configuration loads without errors
- LLM clients created successfully
- Test call to OpenAI works

### Phase 2 ✅
- Workflow context compiles
- Can create workflow instances
- Events persist and replay correctly

### Phase 3 ✅
- Complete workflow generates valid travel plan
- Parallel POI research works (12 concurrent)
- All steps produce correct events
- End-to-end test passes

### Phase 4 ✅
- MCP tools discovered and invoked
- LLM can use MCP tools
- Tool results improve output quality

### Phase 5 ✅
- Can run workflow from CLI
- Results displayed clearly
- Optional: HTTP API accepts requests

### Phase 6 ✅
- Test coverage >80%
- Beautiful HTML output
- Monitoring works
- Documentation complete

---

## When Stuck

### Can't start Phase X?
→ Check prerequisites checklist above

### Step not compiling?
→ Verify all dependencies installed
→ Check workflows4s/llm4s API usage matches documentation

### LLM not returning expected format?
→ Review prompt engineering in tripper-analysis.md
→ Add examples to prompts
→ Validate with structured output

### Parallel execution not working?
→ Review ADR-004 for Cats Effect Parallel usage
→ Verify semaphore created correctly
→ Check concurrency limits in config

### MCP tools not working?
→ Verify MCP server running: `docker ps | grep mcp-gateway`
→ Check network connectivity to localhost:9011
→ Review ADR-006 for integration pattern

### Tests failing?
→ Check mock setup matches real behavior
→ Verify state transitions correct
→ Review event handling logic

---

## Quick Wins

### Can implement quickly to show progress:
1. **Configuration system** (Task 1.1) - 2-3 days, immediate value
2. **Workflow context** (Task 2.1) - 3-4 days, foundation complete
3. **Single workflow step** (Task 3.2) - 3-4 days, first LLM call working
4. **CLI interface** (Task 5.1) - 1-2 days, user-facing progress

### Should NOT start with:
- MCP integration (complex, many dependencies)
- HTTP API (not needed for validation)
- HTML output (polish, not core functionality)
- Comprehensive testing (do incrementally)

---

## Next Steps After Reading This

1. **Read**: Full IMPLEMENTATION_PLAN.md for task details
2. **Setup**: Verify all prerequisites checklist items
3. **Start**: Task 1.1 (Configuration System)
4. **Test**: Each task before moving to next
5. **Iterate**: Build MVP, get feedback, enhance

Good luck! 🚀
