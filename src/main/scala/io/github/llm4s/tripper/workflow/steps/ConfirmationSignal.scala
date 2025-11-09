package io.github.llm4s.tripper.workflow.steps

import io.github.llm4s.tripper.domain.TravelBrief
import workflows4s.wio.SignalDef

/**
 * Signal definition for user confirmation in the travel planning workflow.
 * This signal allows external systems or users to confirm their travel brief
 * and proceed with the planning process.
 */
object ConfirmationSignal {

  /**
   * Request payload for user confirmation.
   * Contains the travel brief that the user has confirmed.
   */
  case class ConfirmationRequest(
    travelBrief: TravelBrief,
    confirmed: Boolean = true,
    message: Option[String] = None
  )

  /**
   * Response payload for user confirmation.
   * Contains acknowledgment and processing status.
   */
  case class ConfirmationResponse(
    accepted: Boolean,
    message: String,
    timestamp: java.time.Instant
  )

  /**
   * Signal definition for user confirmation.
   * Maps confirmation requests to confirmation responses.
   */
  val Confirmation: SignalDef[ConfirmationRequest, ConfirmationResponse] = 
    SignalDef[ConfirmationRequest, ConfirmationResponse]()
}
