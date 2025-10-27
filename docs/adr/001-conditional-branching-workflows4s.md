# ADR-001: Conditional Branching with workflows4s

**Status**: Proposed

## Question

How does workflows4s model conditional branching?

## Context

The Tripper application uses simple confirmation actions for conditional logic (e.g., `confirmExpensiveOperation`). We need to understand how workflows4s handles:
- Conditional execution paths
- User confirmations
- Dynamic workflow branching based on runtime conditions
- Error handling and fallback paths

## Decision

workflows4s provides **three main patterns** for conditional branching:

### 1. Simple Conditional with `flatMap`

For basic if/else branching based on state:

```scala
step1.flatMap { result => 
  if (result.flag) step2 else step3 
}
```

**Use when**: Simple binary decisions based on state.

### 2. Multi-way Branching with `fork`

For complex conditional routing with multiple branches:

```scala
val workflow: WIO.Initial = WIO
  .fork[State, Nothing, State]
  .on { state => 
    if (state.score > 80) Some(state) else None 
  }
  .branch(highScoreBranch)
  .on { state => 
    if (state.score < 40) Some(state) else None 
  }
  .branch(lowScoreBranch)
  .otherwise(mediumScoreBranch)
  .done
```

**Use when**: Multiple conditional paths with an optional default.

### 3. User Confirmation with `handleSignal`

For user approval flows and external input:

```scala
// Define signal for approval
val approvalSignal = SignalDef[ApprovalRequest, ApprovalResponse]()

case class ApprovalReceived(approved: Boolean, reason: String) extends Event

val waitForApproval: WIO[State, Nothing, State] = WIO
  .handleSignal(approvalSignal)
  .using[State]
  .purely { (state, request) =>
    ApprovalReceived(request.approved, request.reason)
  }
  .handleEvent { (state, event) =>
    if (event.approved) state.copy(status = "approved")
    else state.copy(status = "rejected")
  }
  .produceResponse { (state, event) =>
    ApprovalResponse(s"Request processed: ${event.approved}")
  }
  .named("Await User Approval")

// Then branch based on result
waitForApproval.flatMap { state =>
  if (state.status == "approved") expensiveOperation
  else cancelOperation
}
```

**Use when**: Workflow must pause and wait for external input (user decisions, API callbacks).

### Recommended Approach for Tripper

For the `confirmExpensiveOperation` pattern:

```scala
case class ConfirmationRequest(estimatedCost: Double)
case class ConfirmationResponse(confirmed: Boolean)
case class ConfirmationReceived(confirmed: Boolean, timestamp: Long) extends Event

val confirmationSignal = SignalDef[ConfirmationRequest, ConfirmationResponse]()

val confirmExpensiveOperation: WIO[TravelPlanState, Nothing, TravelPlanState] = WIO
  .handleSignal(confirmationSignal)
  .using[TravelPlanState]
  .purely { (state, request) =>
    ConfirmationReceived(
      confirmed = request.confirmed,
      timestamp = System.currentTimeMillis()
    )
  }
  .handleEvent { (state, event) =>
    state.copy(
      userConfirmed = event.confirmed,
      confirmationTimestamp = Some(event.timestamp)
    )
  }
  .produceResponse { (_, event) =>
    ConfirmationResponse(confirmed = event.confirmed)
  }
  .named("Confirm Expensive Operation")

// Workflow composition
val travelPlanWorkflow = 
  confirmExpensiveOperation.flatMap { state =>
    if (state.userConfirmed) {
      findPointsOfInterest >>> researchPOIs >>> generatePlan
    } else {
      cancelWorkflow
    }
  }
```

## Consequences

### Positive

1. **Type-safe branching**: Compiler ensures all paths are valid
2. **Explicit control flow**: No hidden branching, clear workflow structure
3. **Testable**: Each branch can be tested independently
4. **Event-sourced**: All decisions are recorded in events (audit trail)
5. **External input support**: Signals enable user confirmations without blocking

### Negative

1. **More verbose** than imperative if/else (but more explicit)
2. **Signal delivery is one-shot**: Must design for single-use confirmations
3. **Requires understanding of WIO composition**: Learning curve for team

### Trade-offs

- **Simple conditions**: Use `flatMap` for readability
- **Complex routing**: Use `fork` for clarity and exhaustiveness checking
- **User interaction**: Use `handleSignal` for external confirmations
- **Cost gates**: Combine signal handling with conditional branching

## Implementation Notes

1. **Confirmation state**: Add confirmation fields to domain state
   ```scala
   case class TravelPlanState(
     travelBrief: TravelBrief,
     travelers: Travelers,
     userConfirmed: Boolean = false,
     confirmationTimestamp: Option[Long] = None,
     // ... other fields
   )
   ```

2. **Signal delivery**: UI/API layer delivers signals to workflow instance
   ```scala
   val instance = runtime.createInstance("trip-123")
   
   // User clicks "Confirm" button
   instance.deliverSignal(
     confirmationSignal,
     ConfirmationRequest(confirmed = true)
   )
   ```

3. **Timeout handling**: Combine with timers for auto-rejection
   ```scala
   WIO.parallel[State, Nothing, State]
     .apply(Seq(
       waitForApproval,
       WIO.await(5.minutes).handleEvent((s, _) => s.copy(status = "timeout"))
     ))
     .raceAny  // First one wins
     .done
   ```

## References

- workflows4s Core API: Signal Handling section
- workflows4s Usage Examples: Example 3 (Signal Handling), Example 5 (Branching)
- workflows4s Best Practices: Section 5 (Signal Delivery is One-Shot)
