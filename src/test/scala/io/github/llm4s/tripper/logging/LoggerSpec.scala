package io.github.llm4s.tripper.logging

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers
import org.typelevel.log4cats.Logger

class LoggerSpec extends AnyFreeSpec with Matchers {

  "TripperLogger" - {

    "forConfig" - {
      "should create a logger instance" in {
        val result = TripperLogger.forConfig[IO].unsafeRunSync()
        result shouldBe a[Logger[IO]]
      }
    }

    "forLLM" - {
      "should create a logger instance" in {
        val result = TripperLogger.forLLM[IO].unsafeRunSync()
        result shouldBe a[Logger[IO]]
      }
    }

    "forWorkflow" - {
      "should create a logger instance" in {
        val result = TripperLogger.forWorkflow[IO].unsafeRunSync()
        result shouldBe a[Logger[IO]]
      }
    }

    "forAgent" - {
      "should create a logger instance" in {
        val result = TripperLogger.forAgent[IO].unsafeRunSync()
        result shouldBe a[Logger[IO]]
      }
    }

    "named" - {
      "should create a logger with specific name" in {
        val result = TripperLogger.named[IO]("test-logger").unsafeRunSync()
        result shouldBe a[Logger[IO]]
      }
    }

    "forClass" - {
      "should create a logger for specific class" in {
        val result = TripperLogger.forClass[IO](classOf[LoggerSpec]).unsafeRunSync()
        result shouldBe a[Logger[IO]]
      }
    }
  }

  "LoggerExtensions" - {

    "configLoaded" - {
      "should log configuration loading" in {
        val logger = TripperLogger.forConfig[IO].unsafeRunSync()
        
        // This should not throw an exception
        noException should be thrownBy {
          logger.configLoaded("application.conf").unsafeRunSync()
        }
      }
    }

    "llmClientCreated" - {
      "should log LLM client creation" in {
        val logger = TripperLogger.forLLM[IO].unsafeRunSync()
        
        noException should be thrownBy {
          logger.llmClientCreated("openai", "gpt-4").unsafeRunSync()
        }
      }
    }

    "llmCompletion" - {
      "should log LLM completion with metadata" in {
        val logger = TripperLogger.forLLM[IO].unsafeRunSync()
        
        noException should be thrownBy {
          logger.llmCompletion("openai", "gpt-4", 100, 50).unsafeRunSync()
        }
      }
    }

    "workflowStepStarted" - {
      "should log workflow step start" in {
        val logger = TripperLogger.forWorkflow[IO].unsafeRunSync()
        
        noException should be thrownBy {
          logger.workflowStepStarted("workflow-123", "poi-discovery").unsafeRunSync()
        }
      }
    }

    "workflowStepCompleted" - {
      "should log workflow step completion" in {
        val logger = TripperLogger.forWorkflow[IO].unsafeRunSync()
        
        noException should be thrownBy {
          logger.workflowStepCompleted("workflow-123", "poi-discovery", 1500L).unsafeRunSync()
        }
      }
    }

    "workflowStepFailed" - {
      "should log workflow step failure with error" in {
        val logger = TripperLogger.forWorkflow[IO].unsafeRunSync()
        val testError = new RuntimeException("Test error")
        
        noException should be thrownBy {
          logger.workflowStepFailed("workflow-123", "poi-discovery", testError).unsafeRunSync()
        }
      }
    }

    "poisDiscovered" - {
      "should log POI discovery results" in {
        val logger = TripperLogger.forAgent[IO].unsafeRunSync()
        
        noException should be thrownBy {
          logger.poisDiscovered(8, "Paris, France").unsafeRunSync()
        }
      }
    }

    "travelPlanGenerated" - {
      "should log travel plan generation" in {
        val logger = TripperLogger.forAgent[IO].unsafeRunSync()
        
        noException should be thrownBy {
          logger.travelPlanGenerated(5, 12).unsafeRunSync()
        }
      }
    }
  }

  "Integration" - {

    "should work with different logger types" in {
      val configLogger = TripperLogger.forConfig[IO].unsafeRunSync()
      val llmLogger = TripperLogger.forLLM[IO].unsafeRunSync()
      val workflowLogger = TripperLogger.forWorkflow[IO].unsafeRunSync()
      val agentLogger = TripperLogger.forAgent[IO].unsafeRunSync()

      // All loggers should be different instances
      configLogger should not be theSameInstanceAs(llmLogger)
      llmLogger should not be theSameInstanceAs(workflowLogger)
      workflowLogger should not be theSameInstanceAs(agentLogger)

      // All should be Logger instances
      configLogger shouldBe a[Logger[IO]]
      llmLogger shouldBe a[Logger[IO]]
      workflowLogger shouldBe a[Logger[IO]]
      agentLogger shouldBe a[Logger[IO]]
    }

    "should handle concurrent logging" in {
      val logger = TripperLogger.forWorkflow[IO].unsafeRunSync()
      
      val operations = List(
        logger.workflowStepStarted("wf1", "step1"),
        logger.workflowStepStarted("wf2", "step2"),
        logger.workflowStepCompleted("wf1", "step1", 1000L),
        logger.workflowStepCompleted("wf2", "step2", 1500L)
      )
      
      // Should handle concurrent operations without issues
      noException should be thrownBy {
        operations.parSequence.unsafeRunSync()
      }
    }
  }
}
