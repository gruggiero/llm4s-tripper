package io.github.llm4s.tripper

import cats.effect.{IO, IOApp, ExitCode}
import org.typelevel.log4cats.slf4j.Slf4jLogger
//  import org.typelevel.log4cats.Logger


/**
 * Main entry point for the llm4s-tripper application.
 */
object Main extends IOApp {
  
  override def run(args: List[String]): IO[ExitCode] =
    for {
      logger <- Slf4jLogger.create[IO]
      _ <- logger.info("Starting llm4s-tripper application")
      _ <- logger.info("Application scaffolding complete")
      _ <- logger.info("Ready to implement travel planning workflow")
    } yield ExitCode.Success
}
