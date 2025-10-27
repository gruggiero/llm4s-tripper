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
