package io.github.llm4s.tripper.mcp

import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers
import org.scalatest.BeforeAndAfterEach
import scala.concurrent.duration._

class MCPServerRegistrySpec extends AnyFunSuite with Matchers with BeforeAndAfterEach {

  test("MCPServerRegistry should provide Google Maps configuration") {
    val config = MCPServerRegistry.googleMaps
    
    config.name shouldBe "google-maps"
    // Note: MCPServerConfig structure may differ - check actual implementation
    config.timeout shouldBe 30.seconds
  }

  test("MCPServerRegistry should provide Brave Search configuration") {
    val config = MCPServerRegistry.braveSearch
    
    config.name shouldBe "brave-search"
    // Note: MCPServerConfig structure may differ - check actual implementation
    config.timeout shouldBe 30.seconds
  }

  test("MCPServerRegistry should provide Wikipedia configuration") {
    val config = MCPServerRegistry.wikipedia
    
    config.name shouldBe "wikipedia"
    // Note: MCPServerConfig structure may differ - check actual implementation
    config.timeout shouldBe 30.seconds
  }

  test("MCPServerRegistry should provide Puppeteer configuration") {
    val config = MCPServerRegistry.puppeteer
    
    config.name shouldBe "puppeteer"
    // Note: MCPServerConfig structure may differ - check actual implementation
    config.timeout shouldBe 60.seconds
  }

  test("MCPServerRegistry should provide Airbnb configuration") {
    val config = MCPServerRegistry.airbnb
    
    config.name shouldBe "openbnb-airbnb"
    // Note: MCPServerConfig structure may differ - check actual implementation
    config.timeout shouldBe 30.seconds
  }

  test("MCPServerRegistry should provide Fetch configuration") {
    val config = MCPServerRegistry.fetch
    
    config.name shouldBe "fetch"
    // Note: MCPServerConfig structure may differ - check actual implementation
    config.timeout shouldBe 30.seconds
  }

  test("MCPServerRegistry should provide all servers list") {
    val allServers = MCPServerRegistry.allServers
    
    allServers should have size 6
    allServers.map(_.name) should contain allOf (
      "google-maps",
      "brave-search",
      "wikipedia",
      "puppeteer",
      "openbnb-airbnb",
      "fetch"
    )
  }

  test("MCPServerRegistry should have all servers in allServers list") {
    val allServers = MCPServerRegistry.allServers
    val serverNames = allServers.map(_.name).toSet
    
    serverNames should contain allOf (
      "google-maps",
      "brave-search",
      "wikipedia",
      "puppeteer",
      "openbnb-airbnb",
      "fetch"
    )
  }

  test("MCPServerRegistry should have default servers for trip planning") {
    val defaultServers = MCPServerRegistry.defaultServers
    val serverNames = defaultServers.map(_.name).toSet
    
    serverNames should contain allOf (
      "google-maps",
      "brave-search",
      "wikipedia", 
      "openbnb-airbnb"
    )
    
    defaultServers.size shouldBe 4
  }

  test("MCPServerRegistry.getServer should find existing servers") {
    MCPServerRegistry.getServer("google-maps") shouldBe defined
    MCPServerRegistry.getServer("brave-search") shouldBe defined
    MCPServerRegistry.getServer("wikipedia") shouldBe defined
  }

  test("MCPServerRegistry.getServer should return None for non-existent servers") {
    MCPServerRegistry.getServer("non-existent") shouldBe None
    MCPServerRegistry.getServer("") shouldBe None
  }

  test("MCPServerRegistry.parseEnabledServers should parse comma-separated list") {
    val servers = MCPServerRegistry.parseEnabledServers("google-maps,brave-search,wikipedia")
    val serverNames = servers.map(_.name).toSet
    
    serverNames should contain allOf ("google-maps", "brave-search", "wikipedia")
    servers.size shouldBe 3
  }

  test("MCPServerRegistry.parseEnabledServers should handle whitespace") {
    val servers = MCPServerRegistry.parseEnabledServers(" google-maps , brave-search ")
    val serverNames = servers.map(_.name).toSet
    
    serverNames should contain allOf ("google-maps", "brave-search")
    servers.size shouldBe 2
  }

  test("MCPServerRegistry.parseEnabledServers should return default for empty string") {
    val servers = MCPServerRegistry.parseEnabledServers("")
    servers shouldBe MCPServerRegistry.defaultServers
  }

  test("MCPServerRegistry.parseEnabledServers should return default for whitespace-only") {
    val servers = MCPServerRegistry.parseEnabledServers("   ")
    servers shouldBe MCPServerRegistry.defaultServers
  }

  test("MCPServerRegistry.parseEnabledServers should filter unknown servers") {
    val servers = MCPServerRegistry.parseEnabledServers("google-maps,unknown-server,brave-search")
    val serverNames = servers.map(_.name).toSet
    
    serverNames should contain allOf ("google-maps", "brave-search")
    serverNames should not contain ("unknown-server")
    servers.size shouldBe 2
  }
}
