ThisBuild / version := "0.1.0-SNAPSHOT"
ThisBuild / scalaVersion := "3.7.3"
ThisBuild / organization := "io.github.llm4s"

lazy val  `llm4s-tripper`: Project = (project in file("."))
  .dependsOn(
    ProjectRef(file("../../business4s/workflows4s"), "workflows4s-core"),
    ProjectRef(file("../../llm4s/llm4s"), "core")
  )
  .settings(
    name := "llm4s-tripper",
    libraryDependencies ++= Seq(
      // LLM4s - using published version
      //"org.llm4s" %% "llmconnect" % "0.1.1",

      // Cats Effect
      "org.typelevel" %% "cats-effect" % "3.6.3",
      "org.typelevel" %% "cats-core" % "2.12.0",

      // Cats Retry for retry policies
      "com.github.cb372" %% "cats-retry" % "3.1.0",

      // FS2 for streaming
      "co.fs2" %% "fs2-core" % "3.11.0",
      "co.fs2" %% "fs2-io" % "3.11.0",

      // HTTP client
      "org.http4s" %% "http4s-ember-client" % "0.23.31",
      "org.http4s" %% "http4s-ember-server" % "0.23.31",
      "org.http4s" %% "http4s-circe" % "0.23.31",
      "org.http4s" %% "http4s-dsl" % "0.23.31",

      // JSON
      "io.circe" %% "circe-core" % "0.14.10",
      "io.circe" %% "circe-generic" % "0.14.10",
      "io.circe" %% "circe-parser" % "0.14.10",
      "com.lihaoyi" %% "ujson" % "4.2.1",

      // Configuration
      "com.github.pureconfig" %% "pureconfig-core" % "0.17.8",
      "com.github.pureconfig" %% "pureconfig-cats-effect" % "0.17.8",

      // Logging
      "org.typelevel" %% "log4cats-slf4j" % "2.7.0",
      "ch.qos.logback" % "logback-classic" % "1.5.15",

      // CLI argument parsing
      "com.lihaoyi" %% "mainargs" % "0.7.6",

      // Testing
      "org.scalatest" %% "scalatest" % "3.2.19" % Test,
      "org.typelevel" %% "cats-effect-testing-scalatest" % "1.5.0" % Test,
      "org.scalamock" %% "scalamock" % "6.0.0" % Test,
      "com.dimafeng" %% "testcontainers-scala-scalatest" % "0.43.6" % Test,
      "com.dimafeng" %% "testcontainers-scala-mockserver" % "0.43.6" % Test,
      // "org.testcontainers" % "testcontainers" % "2.0.2" % Test,

      "com.github.docker-java" % "docker-java-core" % "3.4.0" % Test,
      "com.github.docker-java" % "docker-java-transport-httpclient5" % "3.4.0" % Test,
      "com.github.docker-java" % "docker-java-api" % "3.4.0" % Test,
      "com.github.docker-java" % "docker-java-transport-httpclient5" % "3.4.0" % Test
    ),
    scalacOptions ++= Seq(
      "-encoding", "UTF-8",
      "-feature",
      "-unchecked",
      "-deprecation",
      "-Xfatal-warnings",
      "-Wunused:all",
      "-Wvalue-discard",
      "-Wnonunit-statement",
      // Suppress Scala 3 migration warnings for http4s jsonOf
      "-Wconf:msg=Implicit parameters should be provided with a `using` clause:s"
    ),
    // Relax warnings for test code
    Test / scalacOptions --= Seq(
      "-Wnonunit-statement",
      "-Wvalue-discard"
    ),
    // Suppress ScalaTest infix operator warnings for tests
    Test / scalacOptions += "-Wconf:msg=Alphanumeric method.*infix:s",
    // Suppress Scala 3 migration warnings for tests
    Test / scalacOptions += "-Wconf:msg=Implicit parameters should be provided with a `using` clause:s",

    // Enable forking to allow System.exit() to work properly
    Compile / run / fork := true
  )
