package io.github.llm4s.tripper.mcp

import cats.effect.IO
import cats.effect.Ref
import cats.effect.std.Semaphore
import scala.concurrent.duration.FiniteDuration

/**
  * A simple, thread-safe rate limiter interface.
  * Implementations must be safe for concurrent use and enforce their policy fairly.
  * Time measurement should use a monotonic time source (e.g., IO.realTime) to avoid wall-clock jumps.
  */
trait RateLimiter {
  /** Acquire a permit, potentially waiting until allowed by the limiter policy. */
  def acquire: IO[Unit]
}

final case class FixedIntervalRateLimiter(
  lastCallRef: Ref[IO, Option[FiniteDuration]],
  semaphore: Semaphore[IO],
  minInterval: FiniteDuration
) extends RateLimiter {

  override def acquire: IO[Unit] = {
    val acquireEffect: IO[Unit] =
      semaphore.permit.use { (_: Unit) =>
        for {
          now: FiniteDuration <- IO.monotonic
          maybeLast: Option[FiniteDuration] <- lastCallRef.get
          _ <- maybeLast match {
            case Some(last: FiniteDuration) =>
              val elapsed: FiniteDuration = now - last
              if (elapsed >= minInterval) IO.unit
              else IO.sleep(minInterval - elapsed)
            case None => IO.unit
          }
          updatedNow <- IO.monotonic
          _ <- lastCallRef.set(Some(updatedNow))
        } yield ()
      }

    acquireEffect
  }
}

object RateLimiter {

  def createFixedInterval(minInterval: FiniteDuration): IO[RateLimiter] = {
    val createRef: IO[Ref[IO, Option[FiniteDuration]]] =
      Ref.of[IO, Option[FiniteDuration]](Option.empty[FiniteDuration])

    val createSemaphore: IO[Semaphore[IO]] =
      Semaphore[IO](1)

    for {
      lastCallRef: Ref[IO, Option[FiniteDuration]] <- createRef
      semaphore: Semaphore[IO] <- createSemaphore
    } yield FixedIntervalRateLimiter(lastCallRef, semaphore, minInterval)
  }
}
