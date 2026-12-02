plugins {
    application
}

// `gokt` (S8-01): `./gradlew :cli:installDist` -> cli/build/install/gokt/bin/gokt
application {
    mainClass.set("gokotlin.cli.MainKt")
    applicationName = "gokt"
    // the gokt-bind sources are located through the repository (POC: the CLI runs from a checkout); GOKT_BIND_DIR overrides
    applicationDefaultJvmArgs = listOf("-Dgokt.bindDir=${rootProject.file("bind").absolutePath}")
}

tasks.withType<Test>().configureEach {
    systemProperty("gokt.repoRoot", rootProject.projectDir.absolutePath)
    workingDir = rootProject.projectDir
}
