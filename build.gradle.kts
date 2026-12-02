plugins {
    alias(libs.plugins.kotlin.jvm) apply false
}

subprojects {
    if (name == "stdlib") return@subprojects // compiled by our own driver, see stdlib/build.gradle.kts (S0-03)

    apply(plugin = "org.jetbrains.kotlin.jvm")

    extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension> {
        jvmToolchain(rootProject.libs.versions.jdk.get().toInt())
    }

    dependencies {
        "testImplementation"(platform(rootProject.libs.junit.bom))
        "testImplementation"(rootProject.libs.junit.jupiter)
        "testRuntimeOnly"(rootProject.libs.junit.launcher)
    }

    tasks.withType<Test>().configureEach { useJUnitPlatform() }
}

project(":compiler:frontend-bridge") {
    dependencies { "implementation"(rootProject.libs.kotlin.compiler) }

    // The stdlib is analysed as sources on every compilation (ADR-0001): ship stdlib/src as classpath resources
    // plus an index (a jar cannot be listed portably). Dev runs and the distributed jar use the same loader.
    val stdlibSrc = rootProject.file("stdlib/src")
    val stdlibResources = layout.buildDirectory.dir("generated/stdlib-resources")
    val syncStdlib = tasks.register("syncStdlibResources") {
        inputs.dir(stdlibSrc)
        outputs.dir(stdlibResources)
        doLast {
            val out = stdlibResources.get().asFile.resolve("gokotlin-stdlib")
            out.deleteRecursively()
            val kts = stdlibSrc.walkTopDown().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }.toList()
            kts.forEach { f -> f.copyTo(out.resolve(f.relativeTo(stdlibSrc).path), overwrite = true) }
            out.resolve("index.txt").writeText(kts.joinToString("\n") { it.relativeTo(stdlibSrc).invariantSeparatorsPath } + "\n")
        }
    }
    extensions.configure<org.gradle.api.tasks.SourceSetContainer> {
        named("main") { resources.srcDir(syncStdlib.map { stdlibResources }) }
    }

    // `:stdlib:checkStdlib` runs this: the stdlib alone must analyse with zero errors.
    tasks.register<Test>("checkStdlib") {
        group = "verification"
        description = "Analyses the gokotlin stdlib alone through the bridge (S0-03)"
        val test = tasks.named<Test>("test").get()
        testClassesDirs = test.testClassesDirs
        classpath = test.classpath
        useJUnitPlatform()
        filter { includeTestsMatching("gokotlin.frontend.StdlibCheckTest") }
    }
}
project(":compiler:backend") {
    dependencies {
        "implementation"(project(":compiler:goast"))
        "implementation"(project(":compiler:frontend-bridge"))
        "implementation"(rootProject.libs.kotlin.compiler)
    }
}
project(":compiler:driver") {
    // irDump (S0-02): `./gradlew :compiler:driver:irDump -Pfiles=a.kt,b.kt [-Pall] [-Pphases=N]`; paths relative to the root project
    tasks.register<JavaExec>("irDump") {
        group = "debugging"
        description = "Prints the IR of the given .kt files (-Pfiles=a.kt,b.kt, -Pall to include the stdlib)"
        val sourceSets = project.extensions.getByType<org.gradle.api.tasks.SourceSetContainer>()
        classpath = sourceSets["main"].runtimeClasspath
        mainClass.set("gokotlin.driver.MainKt")
        workingDir = rootProject.projectDir
        val files = (providers.gradleProperty("files").orNull ?: "").split(',').filter { it.isNotBlank() }
        args = listOf("irDump") + (if (providers.gradleProperty("all").isPresent) listOf("--all") else emptyList()) +
            (providers.gradleProperty("phases").orNull?.let { listOf("--phases=$it") } ?: emptyList()) + files
    }
    dependencies {
        "implementation"(rootProject.libs.kotlin.compiler)
        "implementation"(project(":compiler:frontend-bridge"))
        "implementation"(project(":compiler:backend"))
        "implementation"(project(":compiler:goast"))
    }
}
project(":cli") {
    dependencies { "implementation"(project(":compiler:driver")) }
}
project(":tests:runner") {
    dependencies {
        "implementation"(project(":compiler:driver"))
        "implementation"(project(":cli")) // the e2e runner calls the `gokt build` API (S5-10)
    }

    // goldenTest (S0-06): `./gradlew goldenTest [-Pcase=<name>] [-PupdateGolden]`; spec 07#golden-case-flow
    val goldenTest = tasks.register<JavaExec>("goldenTest") {
        group = "verification"
        description = "Runs every tests/golden and tests/debug case (Delve stage skipped without dlv): compile, gofmt, vet, golden .go, go run, stdout (-Pcase=<name>, -PupdateGolden)"
        val sourceSets = project.extensions.getByType<org.gradle.api.tasks.SourceSetContainer>()
        classpath = sourceSets["main"].runtimeClasspath
        mainClass.set("gokotlin.tests.GoldenRunnerKt")
        workingDir = rootProject.projectDir
        val case = providers.gradleProperty("case").orNull
        args = listOf("--golden", "tests/golden", "--golden", "tests/debug", "--work", "build/golden", "--rt", "rt") +
            (if (!case.isNullOrBlank()) listOf("--case", case) else emptyList()) +
            (if (providers.gradleProperty("updateGolden").isPresent) listOf("--update-golden") else emptyList())
        inputs.dir(rootProject.file("tests/golden"))
        inputs.dir(rootProject.file("tests/debug"))
        inputs.dir(rootProject.file("stdlib/src"))
        outputs.upToDateWhen { false } // always run: the Go toolchain and rt are inputs too
    }
    tasks.named("check") { dependsOn(goldenTest) }

    // e2eTest (S5-10): `./gradlew e2eTest [-Pcase=<project>]`; every tests/e2e/<name>/ is built with gokt and tested; offline (GOPROXY=off)
    tasks.register<JavaExec>("e2eTest") {
        group = "verification"
        description = "Builds and runs the Go-module projects of tests/e2e with gokt (-Pcase=<name>): go test -race ./... or stdout vs expected.out; SKIP when a Go module is not cached"
        val sourceSets = project.extensions.getByType<org.gradle.api.tasks.SourceSetContainer>()
        classpath = sourceSets["main"].runtimeClasspath
        mainClass.set("gokotlin.tests.E2eRunnerKt")
        workingDir = rootProject.projectDir
        environment("GOPROXY", "off")
        val case = providers.gradleProperty("case").orNull
        args = listOf("--e2e", "tests/e2e", "--bind", "bind") + (if (!case.isNullOrBlank()) listOf("--case", case) else emptyList())
        inputs.dir(rootProject.file("tests/e2e"))
        inputs.dir(rootProject.file("stdlib/src"))
        outputs.upToDateWhen { false }
    }
}

// `./gradlew e2eTest` at the root
tasks.register("e2eTest") {
    group = "verification"
    description = "Alias of :tests:runner:e2eTest"
    dependsOn(":tests:runner:e2eTest")
}
