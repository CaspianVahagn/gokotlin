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
    // P-250: the options of a compile in a JVM of its own, the same list as CompilerJvm.ONE_SHOT (compiler/driver/src/shared; StartScriptTest compares them)
    applicationDefaultJvmArgs = listOf("-XX:+UseParallelGC", "-Xmx1536m", "-XX:MaxMetaspaceSize=512m")
}

// P-250: the Unix script also starts from the toolchain's AOT cache (src/startscript/aot.sh, after the line of the default options); the Windows script has the options only
tasks.startScripts {
    val aot = file("src/startscript/aot.sh")
    inputs.file(aot)
    doLast {
        val script = (this as CreateStartScripts).unixScript
        val text = script.readText()
        val line = Regex("(?m)^DEFAULT_JVM_OPTS=.*$").find(text) ?: throw GradleException("the start script has no DEFAULT_JVM_OPTS line")
        script.writeText(text.substring(0, line.range.last + 1) + "\n\n" + aot.readText().trimEnd() + text.substring(line.range.last + 1))
    }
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
    // ProgramNameTest (P-850) reads the texts of every product source: a change of one of them must run the tests again
    inputs.files(listOf("launcher/src/main", "cli/src/main", "gradle-plugin/src/main", "intellij-plugin/src/main", "bind", "rt", "stdlib").map { rootProject.fileTree(it) { exclude("**/build/**") } })
        .withPropertyName("productTexts").withPathSensitivity(PathSensitivity.RELATIVE)
    // NativeDigestTest (P-251) builds the native gokt from gokt/ and compares its build digest with the JVM's
    inputs.dir(rootProject.file("gokt")).withPropertyName("nativeLauncher")
    // P-252d: `init`, `add` and `clean` run the native gokt of this checkout (NativeGokt); P-252c: every command does, and compiles its requests in the test's JVM
    val nativeGokt = rootProject.tasks.named<Exec>("nativeGokt")
    dependsOn(nativeGokt)
    environment("GOKT_NATIVE", nativeGokt.get().outputs.files.singleFile.absolutePath)
    // the toolchain the native gokt reads (request format, digest, extension sources): the jars of installDist, built from the same sources as the classes under test
    val lib = layout.buildDirectory.dir("install/gokt/lib")
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf("-Dgokt.toolchain=" + (lib.get().asFile.listFiles { f -> f.name.endsWith(".jar") } ?: emptyArray()).sortedBy { it.name }.joinToString(File.pathSeparator) { it.absolutePath })
    })
    // P-250: the builds of the tests (the InitTest scaffold, gokt-jvm) create no start-up cache in ~/.gokt/aot; AotCacheTest and StartScriptTest use their own directories
    environment("GOKT_AOT", "off")
}
