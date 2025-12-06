package io.github.llm4s.tripper.mcp

import cats.effect.IO
import io.github.llm4s.tripper.config.ConfigLoader

object ToolRateLimiterConfig {

  val BraveSearchToolName: String = "brave_web_search"
  val WikipediaSearchToolName: String = "search_wikipedia"

  def createDefaultToolLimiters: IO[Map[String, RateLimiter]] = {
    for {
      cfg <- ConfigLoader.loadMCPToolsRateLimits
      braveLimiter <- RateLimiter.createFixedInterval(cfg.braveWebSearch.minInterval)
      wikipediaLimiter <- RateLimiter.createFixedInterval(cfg.searchWikipedia.minInterval)
    } yield Map(
      BraveSearchToolName -> braveLimiter,
      WikipediaSearchToolName -> wikipediaLimiter
    )
  }
}
