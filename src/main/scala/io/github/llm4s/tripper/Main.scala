package io.github.llm4s.tripper

import cats.effect.{IO, IOApp, ExitCode}
import io.github.llm4s.tripper.cli.CLI

/**
 * Main entry point for the llm4s-tripper application.
 * Delegates to CLI for command-line argument parsing and execution.
 * 
 * Task 5.1: CLI Interface implementation.
 */
object Main extends IOApp {
  
  override def run(args: List[String]): IO[ExitCode] = {
    if (args.isEmpty) {
      // Display help if no arguments provided
      CLI.help()
      IO.pure(ExitCode.Success)
    } else {
      // Delegate to CLI for argument parsing and execution
      CLI.run(args.toArray)
    }
  }
}
