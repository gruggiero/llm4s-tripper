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
      // Validate MCP environment before delegating to CLI
      validateMcpEnvironment(args).flatMap { isValid =>
        if (isValid) {
          // Delegate to CLI for argument parsing and execution
          CLI.run(args.toArray)
        } else {
          IO.pure(ExitCode.Error)
        }
      }
    }
  }
  
  /**
   * Validate MCP environment for commands that use --useMcpTools.
   * Returns true if validation passes or command doesn't use MCP tools.
   */
  private def validateMcpEnvironment(args: List[String]): IO[Boolean] = {
    IO.delay {
      val argsArray = args.toArray
      val useMcpTools = argsArray.contains("--useMcpTools")
      
      if (useMcpTools) {
        val env = sys.env.get("TRIPPER_ENV").getOrElse("development")
        val useRealMCP = sys.env.get("USE_REAL_MCP").contains("true")
        
        if (!useRealMCP && env.toLowerCase != "production") {
          System.err.println("❌ Error: Real MCP workflow requires environment configuration:")
          System.err.println("   Set USE_REAL_MCP=true to enable real MCP tools")
          System.err.println("   Or set TRIPPER_ENV=production for production MCP configuration")
          System.err.println("   Otherwise, run without --useMcpTools to use simulated workflow")
          false
        } else {
          true
        }
      } else {
        true
      }
    }
  }
}
