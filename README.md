# llm4s-tripper

A travel planning agent built with llm4s and workflows4s, demonstrating functional programming patterns for agentic AI applications.

## Overview

llm4s-tripper is a Scala 3 application that creates personalized travel itineraries using:
- **llm4s**: Type-safe LLM interactions with structured outputs
- **workflows4s**: Deterministic workflow orchestration
- **Cats Effect**: Functional effect system for IO and concurrency
- **Domain-Driven Design**: Rich domain model with behavior

## Architecture

The application follows a feature-based package organization:

```
io.github.llm4s.tripper/
├── agent/       # Core agent logic and orchestration
├── config/      # Configuration and dependency injection
├── domain/      # Domain model (value objects, aggregates)
├── tools/       # External tool integrations
└── workflow/    # Workflow definitions and state management
```

## Key Patterns

- **Functional Core, Imperative Shell**: Pure domain logic with effects at the edges
- **Type-Safe LLM Interactions**: Circe-based JSON encoding/decoding for structured outputs
- **Explicit State Management**: workflows4s for deterministic workflow execution
- **Parallel Execution**: Cats Effect Parallel typeclass for concurrent operations
- **Configuration as Code**: PureConfig for type-safe configuration

## Prerequisites

- JDK 21+
- sbt 1.10.7+
- Scala 3.7.3

## Getting Started

```bash
# Compile the project
sbt compile

# Run tests
sbt test

# Run the application
sbt run
```

## CLI Usage

The application provides a command-line interface for planning trips:

### Plan a trip with command-line arguments:
```bash
sbt "runMain io.github.llm4s.tripper.Main plan -d Paris,France -s 2025-06-01 -e 2025-06-05 \
  -p art,history -n JohnDoe -i museums,architecture \
  -o my-paris-trip.json"
```

Or with spaces in names (use escaped quotes):
```bash
sbt "runMain io.github.llm4s.tripper.Main plan -d \"Paris, France\" -s 2025-06-01 -e 2025-06-05 \
  -p art,history -n \"John Doe\" -i museums,architecture \
  -o my-paris-trip.json"
```

### Plan from JSON file:
```bash
# Create trip-request.json:
{
  "from": "New York, USA",
  "to": "Paris, France",
  "startDate": "2025-06-01",
  "endDate": "2025-06-05",
  "travelers": [
    {
      "name": "John Doe",
      "interests": ["art", "history"],
      "dietaryRestrictions": [],
      "mobilityConsiderations": null
    }
  ]
}

# Run:
sbt "runMain io.github.llm4s.tripper.Main planFromJson -i trip-request.json -o paris-plan.json"
```

### Verbose output:
```bash
sbt "runMain io.github.llm4s.tripper.Main plan -d Rome,Italy -s 2025-07-01 -e 2025-07-07 \
  -p history,food -n JaneSmith -i ancient-ruins,cuisine \
  -v -o rome-trip.json"
```

### Available Commands:
- `plan`: Plan a trip using command-line arguments
- `planFromJson`: Plan a trip using a JSON input file
- `version`: Display version information
- `help`: Show usage help

### Command Options:
- `-d, --destination`: Destination (required)
- `-s, --startDate`: Start date in YYYY-MM-DD format (required)
- `-e, --endDate`: End date in YYYY-MM-DD format (required)
- `-p, --preferences`: Comma-separated travel preferences
- `-n, --name`: Traveler name
- `-i, --interests`: Comma-separated interests
- `-o, --output`: Output file path (default: travel-plan.json)
- `-v, --verbose`: Enable verbose output
- `-i, --input`: Input JSON file (for planFromJson command)

## Configuration

Configuration is managed through `application.conf` in `src/main/resources`. See `src/main/resources/reference.conf` for available options.

## Dependencies

- **workflows4s** 0.4.0: Workflow orchestration
- **llm4s**: LLM integration (from master branch)
- **Cats Effect** 3.6.3: Effect system
- **http4s** 0.23.31: HTTP client
- **Circe** 0.14.10: JSON handling
- **PureConfig** 0.17.8: Configuration

## License

[Add your license here]
