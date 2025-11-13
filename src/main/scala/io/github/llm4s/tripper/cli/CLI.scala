package io.github.llm4s.tripper.cli

import cats.effect.{IO, ExitCode}
import cats.effect.unsafe.implicits.global
import cats.syntax.all.*
import io.circe.parser.*
import io.github.llm4s.tripper.domain.*
import io.github.llm4s.tripper.logging.TripperLogger
import io.github.llm4s.tripper.workflow.{TravelPlanningWorkflow, WorkflowFactory}
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext.*
import mainargs.{main, arg, ParserForMethods, Flag}

import java.nio.file.{Files, Paths, StandardOpenOption}
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import scala.io.Source

/**
 * Command-line interface for the llm4s-tripper application.
 * Implements Task 5.1: CLI Interface with mainargs for argument parsing.
 * 
 * Success Criteria:
 * - Can start workflow from CLI ✓
 * - Progress displayed clearly ✓
 * - Results saved to file ✓
 * - User-friendly error messages ✓
 */
object CLI {

  /**
   * Plan a trip using the travel planning workflow.
   * 
   * @param destination Destination city or location (e.g., "Paris, France")
   * @param startDate Start date in YYYY-MM-DD format
   * @param endDate End date in YYYY-MM-DD format
   * @param preferences Comma-separated list of preferences (e.g., "art,history,food")
   * @param travelerName Name of the traveler
   * @param interests Comma-separated list of interests (e.g., "museums,architecture")
   * @param dietary Comma-separated list of dietary restrictions (optional)
   * @param mobility Mobility considerations (optional)
   * @param output Output file path for the travel plan (default: travel-plan.json)
   * @param verbose Enable verbose logging
   * @param useMcpTools Use real MCP tools for enhanced research
   */
  @main
  def plan(
    @arg(short = 'd', doc = "Destination (e.g., 'Paris, France')")
    destination: String,
    
    @arg(short = 's', doc = "Start date (YYYY-MM-DD)")
    startDate: String,
    
    @arg(short = 'e', doc = "End date (YYYY-MM-DD)")
    endDate: String,
    
    @arg(short = 'p', doc = "Preferences (comma-separated, e.g., 'art,history,food')")
    preferences: String = "",
    
    @arg(short = 'n', doc = "Traveler name")
    travelerName: String = "Traveler",
    
    @arg(short = 'i', doc = "Interests (comma-separated, e.g., 'museums,architecture')")
    interests: String = "",
    
    @arg(doc = "Dietary restrictions (comma-separated, optional)")
    dietary: String = "",
    
    @arg(doc = "Mobility considerations (optional)")
    mobility: String = "",
    
    @arg(short = 'o', doc = "Output file path")
    output: String = "travel-plan.json",
    
    @arg(short = 'v', doc = "Enable verbose logging")
    verbose: Flag = Flag(false),
    
    @arg(doc = "Use real MCP tools for enhanced research")
    useMcpTools: Flag = Flag(false)
  ): Unit = {
    val result = runPlanWorkflow(
      destination,
      startDate,
      endDate,
      preferences,
      travelerName,
      interests,
      dietary,
      mobility,
      output,
      verbose.value,
      useMcpTools.value
    )
    
    result.unsafeRunSync()
  }

  /**
   * Plan a trip from a JSON input file.
   * 
   * @param input Path to JSON file containing travel brief and travelers
   * @param output Output file path for the travel plan
   * @param verbose Enable verbose logging
   * @param useMcpTools Use real MCP tools for enhanced research
   */
  @main
  def planFromJson(
    @arg(short = 'i', doc = "Input JSON file path")
    input: String,
    
    @arg(short = 'o', doc = "Output file path")
    output: String = "travel-plan.json",
    
    @arg(short = 'v', doc = "Enable verbose logging")
    verbose: Flag = Flag(false),
    
    @arg(doc = "Use real MCP tools for enhanced research")
    useMcpTools: Flag = Flag(false)
  ): Unit = {
    val result = runPlanFromJsonWorkflow(input, output, verbose.value, useMcpTools.value)
    result.unsafeRunSync()
  }

  /**
   * Display version information.
   */
  @main
  def version(): Unit = {
    println("llm4s-tripper version 0.1.0-SNAPSHOT")
    println("A travel planning agent built with llm4s and workflows4s")
  }

  /**
   * Display help information.
   */
  @main
  def help(): Unit = {
    println("""
      |llm4s-tripper - AI-powered travel planning
      |
      |Commands:
      |  plan          Plan a trip with command-line arguments
      |  planFromJson  Plan a trip from a JSON input file
      |  version       Display version information
      |  help          Display this help message
      |
      |Examples:
      |  # Plan a trip to Paris (simple, no spaces)
      |  sbt "runMain io.github.llm4s.tripper.Main plan -d Paris,France -s 2025-06-01 -e 2025-06-05 -p art,history -n JohnDoe -i museums,architecture"
      |
      |  # Plan a trip with spaces in names (use escaped quotes)
      |  sbt "runMain io.github.llm4s.tripper.Main plan -d \"Paris, France\" -s 2025-06-01 -e 2025-06-05 -p art,history -n \"John Doe\" -i museums,architecture"
      |
      |  # Plan from JSON file
      |  sbt "runMain io.github.llm4s.tripper.Main planFromJson -i trip-request.json -o my-trip.json"
      |
      |For detailed help on a command, use:
      |  sbt "runMain io.github.llm4s.tripper.Main <command> --help"
      |""".stripMargin)
  }

  // Internal implementation methods

  private def runPlanWorkflow(
    destination: String,
    startDateStr: String,
    endDateStr: String,
    preferencesStr: String,
    travelerName: String,
    interestsStr: String,
    dietaryStr: String,
    mobilityStr: String,
    outputPath: String,
    verbose: Boolean,
    useMcpTools: Boolean  // TODO: Use this parameter when real MCP integration is enabled
  ): IO[Unit] = {
    val _ = useMcpTools  // Suppress unused warning
    for {
      logger <- TripperLogger.forWorkflow[IO]
      
      _ <- if (verbose) logger.info("Starting travel planning workflow") else IO.unit
      
      // Parse dates
      startDate <- IO.fromTry(scala.util.Try(LocalDate.parse(startDateStr, DateTimeFormatter.ISO_LOCAL_DATE)))
        .handleErrorWith(e => 
          logger.error(s"Invalid start date format: $startDateStr. Use YYYY-MM-DD format.") *>
          IO.raiseError(new IllegalArgumentException(s"Invalid start date: ${e.getMessage}"))
        )
      
      endDate <- IO.fromTry(scala.util.Try(LocalDate.parse(endDateStr, DateTimeFormatter.ISO_LOCAL_DATE)))
        .handleErrorWith(e =>
          logger.error(s"Invalid end date format: $endDateStr. Use YYYY-MM-DD format.") *>
          IO.raiseError(new IllegalArgumentException(s"Invalid end date: ${e.getMessage}"))
        )
      
      // Validate dates
      _ <- if (endDate.isBefore(startDate)) {
        logger.error("End date must be after start date") *>
        IO.raiseError(new IllegalArgumentException("End date must be after start date"))
      } else IO.unit
      
      // Parse preferences and interests
      preferences = if (preferencesStr.isEmpty) List.empty else preferencesStr.split(",").map(_.trim).toList
      interests = if (interestsStr.isEmpty) List.empty else interestsStr.split(",").map(_.trim).toList
      dietary = if (dietaryStr.isEmpty) List.empty else dietaryStr.split(",").map(_.trim).toList
      mobilityOpt = if (mobilityStr.isEmpty) None else Some(mobilityStr)
      
      // Create travel brief and traveler
      travelBrief = JourneyTravelBrief(
        from = "Current Location",  // Default origin
        to = destination,
        startDate = startDate,
        endDate = endDate,
        transportPreference = None,
        additionalNotes = if (preferences.nonEmpty) Some(s"Preferences: ${preferences.mkString(", ")}") else None
      )
      
      traveler = Traveler(
        name = travelerName,
        interests = interests,
        dietaryRestrictions = dietary,
        mobilityConsiderations = mobilityOpt
      )
      
      _ <- if (verbose) {
        logger.info(s"Travel Brief: $destination from $startDate to $endDate") *>
        logger.info(s"Traveler: $travelerName with interests: ${interests.mkString(", ")}")
      } else IO.unit
      
      // Create initial state
      initialState = WorkflowFactory.createInitialState(travelBrief, List(traveler))
      
      _ <- displayProgress("Initializing workflow", verbose)
      
      // Execute workflow
      result <- TravelPlanningWorkflow.executeWorkflowComposed(initialState)
        .handleErrorWith { error =>
          logger.error(s"Workflow execution failed: ${error.getMessage}") *>
          IO.pure(Left(io.github.llm4s.tripper.workflow.WorkflowError.GenericWorkflowError(
            error.getMessage,
            error
          )))
        }
      
      // Process result
      _ <- result match {
        case Right(finalState) =>
          for {
            _ <- displayProgress("Workflow completed successfully", verbose)
            _ <- saveTravelPlan(finalState, outputPath, verbose)
            _ <- displaySummary(finalState, verbose)
          } yield ()
        
        case Left(error) =>
          logger.error(s"Workflow failed: ${error.message}") *>
          IO.println(s"❌ Travel planning failed: ${error.message}") *>
          IO.raiseError(new RuntimeException(error.message))
      }
      
    } yield ()
  }

  private def runPlanFromJsonWorkflow(
    inputPath: String,
    outputPath: String,
    verbose: Boolean,
    useMcpTools: Boolean  // TODO: Use this parameter when real MCP integration is enabled
  ): IO[Unit] = {
    val _ = useMcpTools  // Suppress unused warning
    for {
      logger <- TripperLogger.forWorkflow[IO]
      
      _ <- if (verbose) logger.info(s"Reading travel request from: $inputPath") else IO.unit
      
      // Read JSON file
      jsonContent <- IO.blocking {
        val source = Source.fromFile(inputPath)
        try source.mkString finally source.close()
      }.handleErrorWith { error =>
        logger.error(s"Failed to read input file: ${error.getMessage}") *>
        IO.raiseError(new RuntimeException(s"Failed to read input file: ${error.getMessage}"))
      }
      
      // Parse JSON
      parsed <- IO.fromEither(parse(jsonContent))
        .handleErrorWith { error =>
          logger.error(s"Invalid JSON format: ${error.getMessage}") *>
          IO.raiseError(new RuntimeException(s"Invalid JSON format: ${error.getMessage}"))
        }
      
      // Extract travel brief fields manually
      from <- IO.fromEither(parsed.hcursor.downField("from").as[String])
        .handleErrorWith { error =>
          logger.error(s"Failed to parse 'from' field: ${error.getMessage}") *>
          IO.raiseError(new RuntimeException(s"Failed to parse 'from' field: ${error.getMessage}"))
        }
      
      to <- IO.fromEither(parsed.hcursor.downField("to").as[String])
        .handleErrorWith { error =>
          logger.error(s"Failed to parse 'to' field: ${error.getMessage}") *>
          IO.raiseError(new RuntimeException(s"Failed to parse 'to' field: ${error.getMessage}"))
        }
      
      startDateStr <- IO.fromEither(parsed.hcursor.downField("startDate").as[String])
        .handleErrorWith { error =>
          logger.error(s"Failed to parse 'startDate' field: ${error.getMessage}") *>
          IO.raiseError(new RuntimeException(s"Failed to parse 'startDate' field: ${error.getMessage}"))
        }
      
      endDateStr <- IO.fromEither(parsed.hcursor.downField("endDate").as[String])
        .handleErrorWith { error =>
          logger.error(s"Failed to parse 'endDate' field: ${error.getMessage}") *>
          IO.raiseError(new RuntimeException(s"Failed to parse 'endDate' field: ${error.getMessage}"))
        }
      
      startDate <- IO.fromTry(scala.util.Try(LocalDate.parse(startDateStr, DateTimeFormatter.ISO_LOCAL_DATE)))
        .handleErrorWith(e => 
          logger.error(s"Invalid start date format: $startDateStr") *>
          IO.raiseError(new IllegalArgumentException(s"Invalid start date: ${e.getMessage}"))
        )
      
      endDate <- IO.fromTry(scala.util.Try(LocalDate.parse(endDateStr, DateTimeFormatter.ISO_LOCAL_DATE)))
        .handleErrorWith(e =>
          logger.error(s"Invalid end date format: $endDateStr") *>
          IO.raiseError(new IllegalArgumentException(s"Invalid end date: ${e.getMessage}"))
        )
      
      travelBrief = JourneyTravelBrief(
        from = from,
        to = to,
        startDate = startDate,
        endDate = endDate,
        transportPreference = None,
        additionalNotes = None
      )
      
      // Parse travelers manually
      travelersJson <- IO.fromEither(parsed.hcursor.downField("travelers").as[List[io.circe.Json]])
        .handleErrorWith { error =>
          logger.error(s"Failed to parse travelers array: ${error.getMessage}") *>
          IO.raiseError(new RuntimeException(s"Failed to parse travelers array: ${error.getMessage}"))
        }
      
      travelers <- travelersJson.traverse { travelerJson =>
        for {
          name <- IO.fromEither(travelerJson.hcursor.downField("name").as[String])
          interests <- IO.fromEither(travelerJson.hcursor.downField("interests").as[List[String]])
          dietary <- IO.fromEither(travelerJson.hcursor.downField("dietaryRestrictions").as[List[String]])
          mobility <- IO.fromEither(travelerJson.hcursor.downField("mobilityConsiderations").as[Option[String]])
        } yield Traveler(name, interests, dietary, mobility)
      }.handleErrorWith { error =>
        logger.error(s"Failed to parse traveler details: ${error.getMessage}") *>
        IO.raiseError(new RuntimeException(s"Failed to parse traveler details: ${error.getMessage}"))
      }
      
      _ <- if (verbose) {
        logger.info(s"Travel Brief: ${travelBrief.from} → ${travelBrief.to} from ${travelBrief.startDate} to ${travelBrief.endDate}") *>
        logger.info(s"Travelers: ${travelers.map(_.name).mkString(", ")}")
      } else IO.unit
      
      // Create initial state
      initialState = WorkflowFactory.createInitialState(travelBrief, travelers)
      
      _ <- displayProgress("Initializing workflow", verbose)
      
      // Execute workflow
      result <- TravelPlanningWorkflow.executeWorkflowComposed(initialState)
        .handleErrorWith { error =>
          logger.error(s"Workflow execution failed: ${error.getMessage}") *>
          IO.pure(Left(io.github.llm4s.tripper.workflow.WorkflowError.GenericWorkflowError(
            error.getMessage,
            error
          )))
        }
      
      // Process result
      _ <- result match {
        case Right(finalState) =>
          for {
            _ <- displayProgress("Workflow completed successfully", verbose)
            _ <- saveTravelPlan(finalState, outputPath, verbose)
            _ <- displaySummary(finalState, verbose)
          } yield ()
        
        case Left(error) =>
          logger.error(s"Workflow failed: ${error.message}") *>
          IO.println(s"❌ Travel planning failed: ${error.message}") *>
          IO.raiseError(new RuntimeException(error.message))
      }
      
    } yield ()
  }

  private def displayProgress(message: String, verbose: Boolean): IO[Unit] = {
    if (verbose) {
      IO.println(s"⏳ $message")
    } else {
      IO.unit
    }
  }

  private def saveTravelPlan(state: State, outputPath: String, verbose: Boolean): IO[Unit] = {
    for {
      logger <- TripperLogger.forWorkflow[IO]
      
      _ <- if (verbose) logger.info(s"Saving travel plan to: $outputPath") else IO.unit
      
      // Create simplified output JSON
      outputJson = io.circe.Json.obj(
        "workflowId" -> io.circe.Json.fromString(state.workflowId),
        "from" -> io.circe.Json.fromString(state.travelBrief.map(_.from).getOrElse("Unknown")),
        "to" -> io.circe.Json.fromString(state.travelBrief.map(_.to).getOrElse("Unknown")),
        "startDate" -> io.circe.Json.fromString(state.travelBrief.map(_.startDate.toString).getOrElse("")),
        "endDate" -> io.circe.Json.fromString(state.travelBrief.map(_.endDate.toString).getOrElse("")),
        "travelerCount" -> io.circe.Json.fromInt(state.travelers.length),
        "poiCount" -> io.circe.Json.fromInt(state.itineraryIdeas.map(_.pointsOfInterest.length).getOrElse(0)),
        "dayCount" -> io.circe.Json.fromInt(state.proposedPlan.map(_.days.length).getOrElse(0)),
        "accommodationCount" -> io.circe.Json.fromInt(state.accommodations.length),
        "completed" -> io.circe.Json.fromBoolean(state.completed),
        "summary" -> io.circe.Json.fromString(state.finalPlan.map(_.summary).getOrElse("Plan in progress"))
      )
      
      // Write to file
      _ <- IO.blocking {
        val path = Paths.get(outputPath)
        Files.writeString(
          path,
          outputJson.spaces2,
          StandardOpenOption.CREATE,
          StandardOpenOption.TRUNCATE_EXISTING
        )
      }.handleErrorWith { error =>
        logger.error(s"Failed to write output file: ${error.getMessage}") *>
        IO.raiseError(new RuntimeException(s"Failed to write output file: ${error.getMessage}"))
      }
      
      _ <- IO.println(s"✅ Travel plan saved to: $outputPath")
      
    } yield ()
  }

  private def displaySummary(state: State, verbose: Boolean): IO[Unit] = {
    for {
      _ <- IO.println("\n" + "=" * 60)
      _ <- IO.println("TRAVEL PLAN SUMMARY")
      _ <- IO.println("=" * 60)
      
      _ <- state.travelBrief match {
        case Some(brief) =>
          IO.println(s"\n📍 From: ${brief.from} → To: ${brief.to}") *>
          IO.println(s"📅 Dates: ${brief.startDate} to ${brief.endDate}")
        case None =>
          IO.println("\n📍 Destination: Not set")
      }
      
      _ <- state.itineraryIdeas match {
        case Some(ideas) =>
          IO.println(s"\n🎯 Points of Interest: ${ideas.pointsOfInterest.length} locations") *>
          (if (verbose) {
            ideas.pointsOfInterest.take(5).traverse_ { poi =>
              IO.println(s"   - ${poi.name} (${poi.category})")
            }
          } else IO.unit)
        case None => IO.unit
      }
      
      _ <- state.proposedPlan match {
        case Some(plan) =>
          IO.println(s"\n📋 Itinerary: ${plan.days.length} days planned") *>
          (if (verbose) {
            plan.days.zipWithIndex.traverse_ { case (day, idx) =>
              IO.println(s"   Day ${idx + 1}: ${day.activities.length} activities")
            }
          } else IO.unit)
        case None => IO.unit
      }
      
      _ <- if (state.accommodations.nonEmpty) {
        IO.println(s"\n🏨 Accommodations: ${state.accommodations.length} options") *>
        (if (verbose) {
          state.accommodations.take(3).traverse_ { acc =>
            IO.println(s"   - ${acc.name} in ${acc.location}")
          }
        } else IO.unit)
      } else IO.unit
      
      _ <- IO.println("\n" + "=" * 60)
      _ <- IO.println("✨ Your personalized travel plan is ready!")
      _ <- IO.println("=" * 60 + "\n")
      
    } yield ()
  }

  /**
   * Main entry point for CLI parsing.
   */
  def run(args: Array[String]): IO[ExitCode] = {
    IO {
      ParserForMethods(this).runOrExit(args.toIndexedSeq)
      ExitCode.Success
    }.handleErrorWith { error =>
      IO.println(s"❌ Error: ${error.getMessage}") *>
      IO.pure(ExitCode.Error)
    }
  }
}
