/*
package io.github.llm4s.tripper.cli

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import java.nio.file.Files
import scala.io.Source

/**
 * Comprehensive tests for CLI interface.
 * Tests Task 5.1 success criteria:
 * - Can start workflow from CLI
 * - Progress displayed clearly
 * - Results saved to file
 * - User-friendly error messages
 */
class CLISpec extends AnyFunSuite with Matchers {

  test("CLI should display help when no arguments provided") {
    // This test verifies that help is displayed
    // We can't easily capture stdout in tests, but we can verify the method doesn't crash
    noException should be thrownBy CLI.help()
  }

  test("CLI should display version information") {
    noException should be thrownBy CLI.version()
  }

  test("CLI should handle valid plan command arguments") {
    val tempOutput = Files.createTempFile("cli-test-", ".json")
    
    try {
      // Execute plan command
      val result = IO {
        CLI.plan(
          destination = "Paris, France",
          startDate = "2025-06-01",
          endDate = "2025-06-05",
          preferences = "art,history",
          travelerName = "Test Traveler",
          interests = "museums,architecture",
          dietary = "",
          mobility = "",
          output = tempOutput.toString,
          verbose = mainargs.Flag(false),
          useMcpTools = mainargs.Flag(false)
        )
      }.attempt.unsafeRunSync()
      
      // Verify execution completed
      result.isRight shouldBe true
      
      // Verify output file was created
      Files.exists(tempOutput) shouldBe true
      
      // Verify output file contains valid JSON
      val content = Source.fromFile(tempOutput.toFile).mkString
      content should include("Paris, France")
      content should include("2025-06-01")
      content should include("2025-06-05")
      
    } finally {
      Files.deleteIfExists(tempOutput)
    }
  }

  test("CLI should reject invalid start date format") {
    val tempOutput = Files.createTempFile("cli-test-", ".json")
    
    try {
      val result = IO {
        CLI.plan(
          destination = "Paris, France",
          startDate = "invalid-date",
          endDate = "2025-06-05",
          preferences = "",
          travelerName = "Test",
          interests = "",
          dietary = "",
          mobility = "",
          output = tempOutput.toString,
          verbose = mainargs.Flag(false),
          useMcpTools = mainargs.Flag(false)
        )
      }.attempt.unsafeRunSync()
      
      // Should fail with error
      result.isLeft shouldBe true
      result.left.map(_.getMessage should include("Invalid start date"))
      
    } finally {
      Files.deleteIfExists(tempOutput)
    }
  }

  test("CLI should reject invalid end date format") {
    val tempOutput = Files.createTempFile("cli-test-", ".json")
    
    try {
      val result = IO {
        CLI.plan(
          destination = "Paris, France",
          startDate = "2025-06-01",
          endDate = "not-a-date",
          preferences = "",
          travelerName = "Test",
          interests = "",
          dietary = "",
          mobility = "",
          output = tempOutput.toString,
          verbose = mainargs.Flag(false),
          useMcpTools = mainargs.Flag(false)
        )
      }.attempt.unsafeRunSync()
      
      // Should fail with error
      result.isLeft shouldBe true
      result.left.map(_.getMessage should include("Invalid end date"))
      
    } finally {
      Files.deleteIfExists(tempOutput)
    }
  }

  test("CLI should reject end date before start date") {
    val tempOutput = Files.createTempFile("cli-test-", ".json")
    
    try {
      val result = IO {
        CLI.plan(
          destination = "Paris, France",
          startDate = "2025-06-10",
          endDate = "2025-06-05",
          preferences = "",
          travelerName = "Test",
          interests = "",
          dietary = "",
          mobility = "",
          output = tempOutput.toString,
          verbose = mainargs.Flag(false),
          useMcpTools = mainargs.Flag(false)
        )
      }.attempt.unsafeRunSync()
      
      // Should fail with error
      result.isLeft shouldBe true
      result.left.map(_.getMessage should include("End date must be after start date"))
      
    } finally {
      Files.deleteIfExists(tempOutput)
    }
  }

  test("CLI should parse comma-separated preferences correctly") {
    val tempOutput = Files.createTempFile("cli-test-", ".json")
    
    try {
      val result = IO {
        CLI.plan(
          destination = "Rome, Italy",
          startDate = "2025-07-01",
          endDate = "2025-07-07",
          preferences = "art,history,food,culture",
          travelerName = "Test Traveler",
          interests = "museums,restaurants",
          dietary = "",
          mobility = "",
          output = tempOutput.toString,
          verbose = mainargs.Flag(false),
          useMcpTools = mainargs.Flag(false)
        )
      }.attempt.unsafeRunSync()
      
      result.isRight shouldBe true
      
      // Verify output was created
      val content = Source.fromFile(tempOutput.toFile).mkString
      content should include("Rome, Italy")
      content should include("2025-07-01")
      content should include("2025-07-07")
      
    } finally {
      Files.deleteIfExists(tempOutput)
    }
  }

  test("CLI should handle dietary restrictions and mobility considerations") {
    val tempOutput = Files.createTempFile("cli-test-", ".json")
    
    try {
      val result = IO {
        CLI.plan(
          destination = "Tokyo, Japan",
          startDate = "2025-08-01",
          endDate = "2025-08-10",
          preferences = "culture,food",
          travelerName = "Test Traveler",
          interests = "temples,cuisine",
          dietary = "vegetarian,gluten-free",
          mobility = "Wheelchair accessible",
          output = tempOutput.toString,
          verbose = mainargs.Flag(false),
          useMcpTools = mainargs.Flag(false)
        )
      }.attempt.unsafeRunSync()
      
      result.isRight shouldBe true
      
      // Verify output was created
      val content = Source.fromFile(tempOutput.toFile).mkString
      content should include("Tokyo, Japan")
      content should include("2025-08-01")
      content should include("2025-08-10")
      
    } finally {
      Files.deleteIfExists(tempOutput)
    }
  }

  test("CLI should handle verbose flag") {
    val tempOutput = Files.createTempFile("cli-test-", ".json")
    
    try {
      val result = IO {
        CLI.plan(
          destination = "London, UK",
          startDate = "2025-09-01",
          endDate = "2025-09-05",
          preferences = "history",
          travelerName = "Verbose Traveler",
          interests = "museums",
          dietary = "",
          mobility = "",
          output = tempOutput.toString,
          verbose = mainargs.Flag(true),
          useMcpTools = mainargs.Flag(false)
        )
      }.attempt.unsafeRunSync()
      
      result.isRight shouldBe true
      Files.exists(tempOutput) shouldBe true
      
    } finally {
      Files.deleteIfExists(tempOutput)
    }
  }

  test("CLI should handle planFromJson with valid input") {
    val tempInput = Files.createTempFile("cli-input-", ".json")
    val tempOutput = Files.createTempFile("cli-output-", ".json")
    
    try {
      // Create input JSON manually
      val inputJson = io.circe.Json.obj(
        "from" -> io.circe.Json.fromString("Madrid, Spain"),
        "to" -> io.circe.Json.fromString("Barcelona, Spain"),
        "startDate" -> io.circe.Json.fromString("2025-10-01"),
        "endDate" -> io.circe.Json.fromString("2025-10-07"),
        "travelers" -> io.circe.Json.arr(
          io.circe.Json.obj(
            "name" -> io.circe.Json.fromString("JSON Traveler"),
            "interests" -> io.circe.Json.arr(
              io.circe.Json.fromString("Gaudi"),
              io.circe.Json.fromString("seafood")
            ),
            "dietaryRestrictions" -> io.circe.Json.arr(
              io.circe.Json.fromString("pescatarian")
            ),
            "mobilityConsiderations" -> io.circe.Json.Null
          )
        )
      )
      
      Files.writeString(tempInput, inputJson.spaces2)
      
      // Execute planFromJson
      val result = IO {
        CLI.planFromJson(
          input = tempInput.toString,
          output = tempOutput.toString,
          verbose = mainargs.Flag(false),
          useMcpTools = mainargs.Flag(false)
        )
      }.attempt.unsafeRunSync()
      
      result.isRight shouldBe true
      Files.exists(tempOutput) shouldBe true
      
      // Verify output contains expected data
      val content = Source.fromFile(tempOutput.toFile).mkString
      content should include("Barcelona, Spain")
      content should include("2025-10-01")
      
    } finally {
      Files.deleteIfExists(tempInput)
      Files.deleteIfExists(tempOutput)
    }
  }

  test("CLI should handle planFromJson with missing file") {
    val tempOutput = Files.createTempFile("cli-output-", ".json")
    
    try {
      val result = IO {
        CLI.planFromJson(
          input = "/nonexistent/file.json",
          output = tempOutput.toString,
          verbose = mainargs.Flag(false),
          useMcpTools = mainargs.Flag(false)
        )
      }.attempt.unsafeRunSync()
      
      // Should fail with error
      result.isLeft shouldBe true
      result.left.map(_.getMessage should include("Failed to read input file"))
      
    } finally {
      Files.deleteIfExists(tempOutput)
    }
  }

  test("CLI should handle planFromJson with invalid JSON") {
    val tempInput = Files.createTempFile("cli-input-", ".json")
    val tempOutput = Files.createTempFile("cli-output-", ".json")
    
    try {
      // Write invalid JSON
      Files.writeString(tempInput, "{ invalid json }")
      
      val result = IO {
        CLI.planFromJson(
          input = tempInput.toString,
          output = tempOutput.toString,
          verbose = mainargs.Flag(false),
          useMcpTools = mainargs.Flag(false)
        )
      }.attempt.unsafeRunSync()
      
      // Should fail with error
      result.isLeft shouldBe true
      result.left.map(_.getMessage should include("Invalid JSON"))
      
    } finally {
      Files.deleteIfExists(tempInput)
      Files.deleteIfExists(tempOutput)
    }
  }

  test("CLI should handle planFromJson with missing travelBrief field") {
    val tempInput = Files.createTempFile("cli-input-", ".json")
    val tempOutput = Files.createTempFile("cli-output-", ".json")
    
    try {
      // Write JSON without required fields
      val inputJson = io.circe.Json.obj(
        "travelers" -> io.circe.Json.arr()
      )
      Files.writeString(tempInput, inputJson.spaces2)
      
      val result = IO {
        CLI.planFromJson(
          input = tempInput.toString,
          output = tempOutput.toString,
          verbose = mainargs.Flag(false),
          useMcpTools = mainargs.Flag(false)
        )
      }.attempt.unsafeRunSync()
      
      // Should fail with error
      result.isLeft shouldBe true
      result.left.map(_.getMessage should include("Failed to parse 'from' field"))
      
    } finally {
      Files.deleteIfExists(tempInput)
      Files.deleteIfExists(tempOutput)
    }
  }

  test("CLI should create output file with correct structure") {
    val tempOutput = Files.createTempFile("cli-structure-", ".json")
    
    try {
      val result = IO {
        CLI.plan(
          destination = "Amsterdam, Netherlands",
          startDate = "2025-11-01",
          endDate = "2025-11-05",
          preferences = "art,canals",
          travelerName = "Structure Test",
          interests = "museums,cycling",
          dietary = "",
          mobility = "",
          output = tempOutput.toString,
          verbose = mainargs.Flag(false),
          useMcpTools = mainargs.Flag(false)
        )
      }.attempt.unsafeRunSync()
      
      result.isRight shouldBe true
      
      // Parse output and verify structure
      val content = Source.fromFile(tempOutput.toFile).mkString
      val json = io.circe.parser.parse(content)
      
      json.isRight shouldBe true
      json.foreach { j =>
        j.hcursor.downField("workflowId").succeeded shouldBe true
        j.hcursor.downField("from").succeeded shouldBe true
        j.hcursor.downField("to").succeeded shouldBe true
        j.hcursor.downField("startDate").succeeded shouldBe true
        j.hcursor.downField("endDate").succeeded shouldBe true
        j.hcursor.downField("travelerCount").succeeded shouldBe true
        j.hcursor.downField("completed").succeeded shouldBe true
      }
      
    } finally {
      Files.deleteIfExists(tempOutput)
    }
  }

  test("CLI should handle empty preferences and interests") {
    val tempOutput = Files.createTempFile("cli-empty-", ".json")
    
    try {
      val result = IO {
        CLI.plan(
          destination = "Berlin, Germany",
          startDate = "2025-12-01",
          endDate = "2025-12-05",
          preferences = "",
          travelerName = "Minimal Traveler",
          interests = "",
          dietary = "",
          mobility = "",
          output = tempOutput.toString,
          verbose = mainargs.Flag(false),
          useMcpTools = mainargs.Flag(false)
        )
      }.attempt.unsafeRunSync()
      
      result.isRight shouldBe true
      Files.exists(tempOutput) shouldBe true
      
    } finally {
      Files.deleteIfExists(tempOutput)
    }
  }

  test("CLI should handle custom output path") {
    val customPath = Files.createTempDirectory("cli-test-").resolve("custom-plan.json")
    
    try {
      val result = IO {
        CLI.plan(
          destination = "Vienna, Austria",
          startDate = "2026-01-01",
          endDate = "2026-01-07",
          preferences = "music,coffee",
          travelerName = "Custom Path Test",
          interests = "classical music",
          dietary = "",
          mobility = "",
          output = customPath.toString,
          verbose = mainargs.Flag(false),
          useMcpTools = mainargs.Flag(false)
        )
      }.attempt.unsafeRunSync()
      
      result.isRight shouldBe true
      Files.exists(customPath) shouldBe true
      
    } finally {
      Files.deleteIfExists(customPath)
      Files.deleteIfExists(customPath.getParent)
    }
  }

  test("CLI run method should handle help command") {
    noException should be thrownBy {
      CLI.run(Array("help")).unsafeRunSync()
    }
  }

  test("CLI run method should handle version command") {
    noException should be thrownBy {
      CLI.run(Array("version")).unsafeRunSync()
    }
  }
}
*/