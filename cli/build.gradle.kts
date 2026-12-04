plugins {
    application
}

// The JVM CLI (S8-01): `./gradlew :cli:installDist` -> cli/build/install/gokt/bin/gokt-jvm. The script is `gokt-jvm` since P-51 (ADR-0033 #5): `gokt` is the native launcher
// (gokt/, written in gokotlin). The install directory and the zip keep the name `gokt` (the Gradle plugin's `goktHome` and the release asset), the main class stays `gokotlin.cli.MainKt`.
application {
    mainClass.set("gokotlin.cli.MainKt")
    applicationName = "gokt-jvm"
    // the gokt-bind sources are located through the repository (POC: the CLI runs from a checkout); GOKT_BIND_DIR overrides
    applicationDefaultJvmArgs = listOf("-Dgokt.bindDir=${rootProject.file("bind").absolutePath}")
}

distributions {
    main { distributionBaseName = "gokt" }
}

tasks.withType<Test>().configureEach {
    // the `gokt init` test (S8-07) builds a scaffold whose Gradle plugin runs this distribution
    dependsOn(tasks.installDist)
    systemProperty("gokt.repoRoot", rootProject.projectDir.absolutePath)
    systemProperty("gokt.bindDir", rootProject.file("bind").absolutePath) // `Cli.execute` takes the bind module from here, like the installed gokt
    workingDir = rootProject.projectDir
}
