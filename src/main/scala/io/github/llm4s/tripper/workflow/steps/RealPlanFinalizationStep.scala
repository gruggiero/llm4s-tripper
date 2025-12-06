package io.github.llm4s.tripper.workflow.steps

import cats.effect.IO
import io.github.llm4s.tripper.domain._
import io.github.llm4s.tripper.llm.ConfiguredClients
import io.github.llm4s.tripper.workflow.TravelPlanningWorkflowContext._
import io.github.llm4s.tripper.workflow.WorkflowError
import org.llm4s.llmconnect.model.Conversation
import org.typelevel.log4cats.Logger

/**
 * Request for plan finalization.
 */
final case class RealFinalizationRequest(
  proposedPlan: ProposedTravelPlan,
  accommodations: List[Stay],
  travelers: List[Traveler],
  addPracticalTips: Boolean = true,
  addBudgetEstimate: Boolean = true
)

/**
 * Response containing finalized travel plan.
 */
final case class RealFinalizationResponse(
  finalPlan: TravelPlan,
  finalizationTimestamp: Long
)

object RealPlanFinalizationStep {

  /**
   * Create a real plan finalization workflow step.
   *
   * @param llmClients Pre-configured LLM clients for finalization
   * @param logger Logger for this step
   * @return Workflow function that finalizes travel plans using LLM
   */
  def apply(
    llmClients: ConfiguredClients,
    logger: Logger[IO]
  ): TravelPlanningState => IO[Either[WorkflowError, TravelPlanningState]] = {
    (state: TravelPlanningState) =>
      (for {
        _ <- logger.info(s"Starting real plan finalization for ${state.travelBrief.map(_.to).getOrElse("unknown")}")
        
        // Extract required data from state
        proposedPlan <- IO.fromOption(state.proposedPlan)(
          WorkflowError.PlanFinalizationWorkflowError("Missing proposed plan", new RuntimeException("No proposed plan"))
        )
        
        travelBrief <- IO.fromOption(state.travelBrief)(
          WorkflowError.PlanFinalizationWorkflowError("Missing travel brief", new RuntimeException("No travel brief"))
        )
        
        // Build finalization request
        request = RealFinalizationRequest(
          proposedPlan = proposedPlan,
          accommodations = state.accommodations,
          travelers = state.travelers
        )
        
        // Finalize plan using LLM
        finalPlan <- finalizePlanWithLLM(request, travelBrief, llmClients, logger)
        
        // Update state with final plan and mark as completed
        updatedState = state.copy(
          finalPlan = Some(finalPlan),
          completed = true
        )
        
        _ <- logger.info(s"Plan finalization completed: ${finalPlan.days.length} days finalized")
        
      } yield Right(updatedState)).attempt.map {
        case Right(result) => result
        case Left(error) => Left(error match {
          case workflowError: WorkflowError => workflowError
          case other => WorkflowError.PlanFinalizationWorkflowError(
            s"Plan finalization failed: ${other.getMessage}",
            other
          )
        })
      }
  }

  private def finalizePlanWithLLM(
    request: RealFinalizationRequest,
    travelBrief: TravelBrief,
    llmClients: ConfiguredClients,
    logger: Logger[IO]
  ): IO[TravelPlan] = {
    for {
      _ <- logger.debug("Generating final travel plan with LLM polish")
      
      // Build prompt for LLM finalization
      prompt = buildFinalizationPrompt(request, travelBrief)
      
      // Call LLM for final polish and tips
      conversation = Conversation(List(
        org.llm4s.llmconnect.model.SystemMessage("You are a travel planning expert. Finalize the travel plan with practical tips and ensure consistency."),
        org.llm4s.llmconnect.model.UserMessage(prompt)
      ))
      
      completion <- IO.fromEither(
        llmClients.plannerClient.complete(conversation, llmClients.plannerOptions)
          .left.map(err => new RuntimeException(err.toString))
      )
      
      // Parse and enhance the plan
      finalPlan = enhancePlanWithLLMResponse(request, completion.toString, travelBrief)
      
    } yield finalPlan
  }

  private def buildFinalizationPrompt(
    request: RealFinalizationRequest,
    travelBrief: TravelBrief
  ): String = {
    s"""
    |Please finalize this travel plan for ${travelBrief.to}:
    |
    |Trip Duration: ${travelBrief.startDate} to ${travelBrief.endDate}
    |Travelers: ${request.travelers.map(_.name).mkString(", ")}
    |
    |Proposed Itinerary:
    |${request.proposedPlan.days.zipWithIndex.map { case (day, i) =>
      s"Day ${i + 1}: ${day.activities.map(_.name).mkString(", ")}"
    }.mkString("\n")}
    |
    |Accommodations:
    |${request.accommodations.map(a => s"- ${a.name} (${a.location})").mkString("\n")}
    |
    |Please provide:
    |1. Any timing adjustments for better flow
    |2. Practical tips for each day
    |3. Estimated budget breakdown
    |4. Packing suggestions
    |5. Local customs or etiquette tips
    |
    |Format your response with clear sections:
    |## Practical Tips
    |- tip1
    |- tip2
    |
    |## Budget Breakdown
    |- Accommodation: [amount]
    |- Activities: [amount]
    |- Meals: [amount]
    |
    |## Packing List
    |- item1
    |- item2
    |
    |## Local Tips
    |- tip1
    |- tip2
    """.stripMargin
  }

  private def enhancePlanWithLLMResponse(
    request: RealFinalizationRequest,
    llmResponse: String,
    travelBrief: TravelBrief
  ): TravelPlan = {
    // Create final plan from proposed plan + accommodations + LLM enhancements
    val budgetInfo = calculateBudgetInfo(request)
    val tipsInfo = extractTipsFromLLMResponse(llmResponse)
    val packingInfo = extractPackingListFromLLMResponse(llmResponse)
    
    // Enhance the summary with budget and tips
    val enhancedSummary = s"""
    |${request.proposedPlan.summary}
    |
    |## Budget Information
    |${budgetInfo}
    |
    |## Practical Tips
    |${tipsInfo.map(tip => s"- $tip").mkString("\n")}
    |
    |## Packing List
    |${packingInfo.map(item => s"- $item").mkString("\n")}
    |""".stripMargin
    
    // Create enhanced HTML content
    val enhancedHtmlContent = createEnhancedHtmlContent(llmResponse, budgetInfo, tipsInfo, packingInfo)
    
    TravelPlan(
      days = request.proposedPlan.days.map { day =>
        Day(
          date = day.date,
          locationAndCountry = travelBrief.to,
          activities = day.activities,
          notes = Some(s"${day.notes.getOrElse("")}\n\nTips: See enhanced summary")
        )
      },
      accommodations = request.accommodations,
      summary = enhancedSummary.trim,
      htmlContent = Some(enhancedHtmlContent)
    )
  }

  private def calculateBudgetInfo(request: RealFinalizationRequest): String = {
    // Since Stay only has priceRange as Option[String], we can't do precise calculations
    // Instead, we'll provide budget estimates based on available information
    val accommodationCount = request.accommodations.length
    val daysCount = request.proposedPlan.days.length
    val travelersCount = request.travelers.length
    
    s"""Budget Estimate:
       |- Accommodations: ${accommodationCount} stays for ${daysCount} days
       |- Activities: ${request.proposedPlan.days.flatMap(_.activities).length} activities planned
       |- Estimated meals: $daysCount days × $travelersCount travelers
       |- Note: Check individual accommodation listings for specific pricing"""
  }

  private def extractTipsFromLLMResponse(response: String): List[String] = {
    // Extract practical tips from LLM response
    val practicalTipsSection = extractSection(response, "## Practical Tips")
    practicalTipsSection match {
      case Some(section) =>
        section.split("\n")
          .filter(line => line.trim.startsWith("-") || line.trim.startsWith("•"))
          .map(line => line.trim.stripPrefix("-").stripPrefix("•").trim)
          .filter(_.nonEmpty)
          .toList
      case None =>
        // Fallback: extract any bullet points
        response.split("\n")
          .filter(line => line.trim.startsWith("-") || line.trim.startsWith("•"))
          .map(line => line.trim.stripPrefix("-").stripPrefix("•").trim)
          .filter(_.nonEmpty)
          .take(10)
          .toList
    }
  }

  private def extractPackingListFromLLMResponse(response: String): List[String] = {
    // Extract packing suggestions from LLM response
    val packingSection = extractSection(response, "## Packing List")
    packingSection match {
      case Some(section) =>
        section.split("\n")
          .filter(line => line.trim.startsWith("-") || line.trim.startsWith("•"))
          .map(line => line.trim.stripPrefix("-").stripPrefix("•").trim)
          .filter(_.nonEmpty)
          .take(15)
          .toList
      case None =>
        // Fallback: look for packing-related content
        val packingIndex = response.toLowerCase.indexOf("packing")
        if (packingIndex >= 0) {
          response.substring(packingIndex)
            .split("\n")
            .filter(line => line.trim.startsWith("-") || line.trim.startsWith("•"))
            .map(line => line.trim.stripPrefix("-").stripPrefix("•").trim)
            .filter(_.nonEmpty)
            .take(10)
            .toList
        } else {
          List.empty
        }
    }
  }

  private def extractSection(response: String, sectionHeader: String): Option[String] = {
    val startIndex = response.indexOf(sectionHeader)
    if (startIndex >= 0) {
      val afterHeader = response.substring(startIndex + sectionHeader.length).trim
      val nextHeaderIndex = afterHeader.indexOf("## ")
      val sectionContent = if (nextHeaderIndex >= 0) {
        afterHeader.substring(0, nextHeaderIndex).trim
      } else {
        afterHeader.trim
      }
      Some(sectionContent)
    } else {
      None
    }
  }

  private def createEnhancedHtmlContent(
    llmResponse: String,
    budgetInfo: String,
    tipsInfo: List[String],
    packingInfo: List[String]
  ): String = {
    s"""
    |<!DOCTYPE html>
    |<html>
    |<head>
    |  <title>Finalized Travel Plan</title>
    |  <style>
    |    body { font-family: Arial, sans-serif; margin: 40px; }
    |    .section { margin: 20px 0; padding: 15px; border: 1px solid #ddd; border-radius: 5px; }
    |    .tip { margin: 5px 0; }
    |  </style>
    |</head>
    |<body>
    |  <h1>Finalized Travel Plan</h1>
    |  
    |  <div class="section">
    |    <h2>Budget Information</h2>
    |    <pre>$budgetInfo</pre>
    |  </div>
    |  
    |  <div class="section">
    |    <h2>Practical Tips</h2>
    |    ${tipsInfo.map(tip => s"<div class='tip'>• $tip</div>").mkString("\n")}
    |  </div>
    |  
    |  <div class="section">
    |    <h2>Packing List</h2>
    |    ${packingInfo.map(item => s"<div class='tip'>• $item</div>").mkString("\n")}
    |  </div>
    |  
    |  <div class="section">
    |    <h2>LLM Recommendations</h2>
    |    <pre>$llmResponse</pre>
    |  </div>
    |</body>
    |</html>
    |""".stripMargin
  }
}
