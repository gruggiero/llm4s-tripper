# Travel Planning Workflow State Transitions

This document describes the state transitions in the travel planning workflow, showing how events drive the progression from initial input to final travel plan.

## State Structure

The workflow state (`TravelPlanningWorkflowContext.State`) contains:

- **workflowId**: Unique identifier for the workflow instance
- **startTime**: When the workflow began
- **travelBrief**: User's travel request (input)
- **itineraryIdeas**: Discovered points of interest
- **poiFindings**: Researched POI details
- **proposedPlan**: Initial travel plan (before accommodations)
- **accommodations**: Found accommodation options
- **finalPlan**: Complete travel plan with accommodations
- **errors**: Accumulated errors during execution
- **completed**: Whether the workflow is finished

## Event-Driven State Transitions

### 1. UserConfirmed Event
**Trigger**: User submits travel brief
**State Changes**:
- Sets `travelBrief` to the provided brief
- Clears any previous errors
- Progress: 16.7%

```scala
// Before
State(workflowId = "wf-123", travelBrief = None, ...)

// After UserConfirmed(brief)
State(workflowId = "wf-123", travelBrief = Some(brief), errors = List.empty, ...)
```

### 2. POIsDiscovered Event
**Trigger**: POI discovery phase completes
**State Changes**:
- Sets `itineraryIdeas` to discovered POIs
- Progress: 33.3%

```scala
// Before
State(..., itineraryIdeas = None, ...)

// After POIsDiscovered(ideas)
State(..., itineraryIdeas = Some(ideas), ...)
```

### 3. AllPOIsResearched Event
**Trigger**: POI research phase completes
**State Changes**:
- Sets `poiFindings` to researched POI details
- Progress: 50.0%

```scala
// Before
State(..., poiFindings = None, ...)

// After AllPOIsResearched(findings)
State(..., poiFindings = Some(findings), ...)
```

### 4. PlanProposed Event
**Trigger**: Initial travel plan generated
**State Changes**:
- Sets `proposedPlan` to the generated plan
- Progress: 66.7%

```scala
// Before
State(..., proposedPlan = None, ...)

// After PlanProposed(plan)
State(..., proposedPlan = Some(plan), ...)
```

### 5. AccommodationsFound Event
**Trigger**: Accommodation search completes
**State Changes**:
- Sets `accommodations` to found stays
- Progress: 83.3%

```scala
// Before
State(..., accommodations = List.empty, ...)

// After AccommodationsFound(stays)
State(..., accommodations = stays, ...)
```

### 6. PlanFinalized Event
**Trigger**: Final travel plan created
**State Changes**:
- Sets `finalPlan` to complete plan
- Sets `completed` to true
- Progress: 100.0%

```scala
// Before
State(..., finalPlan = None, completed = false, ...)

// After PlanFinalized(finalPlan)
State(..., finalPlan = Some(finalPlan), completed = true, ...)
```

### 7. ErrorOccurred Event
**Trigger**: Any step encounters an error
**State Changes**:
- Adds error to `errors` list
- Does not affect other state components

```scala
// Before
State(..., errors = List("previous error"), ...)

// After ErrorOccurred("new error")
State(..., errors = List("new error", "previous error"), ...)
```

### 8. WorkflowReset Event
**Trigger**: Manual reset or recovery attempt
**State Changes**:
- Resets all workflow data to initial state
- Preserves `workflowId` and `startTime`
- Adds reset reason to errors

```scala
// Before
State(workflowId = "wf-123", startTime = original, travelBrief = Some(brief), ...)

// After WorkflowReset("user request")
State(workflowId = "wf-123", startTime = original, travelBrief = None, 
     errors = List("Workflow reset: user request"), ...)
```

## Workflow Progression Flow

```
Initial State
    ↓
UserConfirmed → [travelBrief set]
    ↓
POIsDiscovered → [itineraryIdeas set]
    ↓
AllPOIsResearched → [poiFindings set]
    ↓
PlanProposed → [proposedPlan set]
    ↓
AccommodationsFound → [accommodations set]
    ↓
PlanFinalized → [finalPlan set, completed = true]
```

## Error Handling

- Errors are accumulated in the `errors` list
- `UserConfirmed` clears previous errors (fresh start)
- `ErrorOccurred` adds errors without disrupting workflow state
- `WorkflowReset` provides recovery mechanism

## State Validation

The workflow provides utility methods:

- `isCompleted(state)`: Checks if workflow is fully complete
- `hasErrors(state)`: Checks if any errors occurred
- `getProgress(state)`: Returns completion percentage (0-100%)

## Usage Example

```scala
val context = TravelPlanningWorkflowContext
val initialState = context.initialState("wf-123")

// Progress through workflow
val state1 = context.applyEvent(initialState, Event.UserConfirmed(brief))
val state2 = context.applyEvent(state1, Event.POIsDiscovered(ideas))
// ... continue until final state

// Check completion
if (context.isCompleted(finalState)) {
  // Workflow complete!
}
```
