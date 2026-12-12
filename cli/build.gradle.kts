plugins {
    application
}

// The JVM CLI (S8-01): `./gradlew :cli:installDist` -> cli/build/install/gokt/bin/gokt-jvm. The script is `gokt-jvm` since P-51 (ADR-0033 #5): `gokt` is the native launcher
// (gokt/, written in gokotlin). The install directory and the zip keep the name `gokt` (the Gradle plugin's `goktHome` and the release asset), the main class stays `gokotlin.cli.MainKt`.
application {
    mainClass.set("gokotlin.cli.MainKt")
    applicationName = "gokt-jvm"
    // no -Dgokt.bindDir: an absolute path of the build machine would end up in the release zip (P-85). BindSetup finds the checkout's bind/ from the
    // install directory, or installs gokt-bind with `go install`; GOKT_BIND / GOKT_BIND_DIR override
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
    // NativeDigestTest (P-251) builds the native gokt from gokt/ and compares its build digest with the JVM's
    inputs.dir(rootProject.file("gokt")).withPropertyName("nativeLauncher")
}
