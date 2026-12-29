import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    id("io.github.caspianvahagn.gokotlin") apply false // the IDE modules below (S8-06)
    idea
}

// IntelliJ's Gradle import takes these as excluded folders: agent worktrees (full checkouts, gigabytes) and other generated trees are not indexed
idea { module { excludeDirs.addAll(listOf(".claude", ".kotlin", "documentation-static", "build").map { file(it) }) } }

// The release version of every artifact (lockstep, T24, docs/release.md), as the Maven version: VERSION (JitPack sets it to the tag) > -Pgokt.version > gokt.version of gradle.properties,
// as it is (ADR-0037, P-95: `X.Y.Z`; JitPack serves the tag verbatim, and the root tag has no `v`). The Go version, `v` + it (the tags `rt/vX.Y.Z`), is derived where it is needed (BuildInfo.goVersionOf, the plugin's goModuleVersionOf, the launcher's goVersionOf). gradle-plugin/ computes the same Maven version.
val goktVersion: String = System.getenv("VERSION")?.takeIf { it.isNotBlank() } ?: providers.gradleProperty("gokt.version").get()
allprojects { version = goktVersion }

subprojects {
    if (name == "stdlib") return@subprojects // compiled by our own driver, see stdlib/build.gradle.kts (S0-03)
    if (name.startsWith("ide-")) return@subprojects // IDE analysis modules, see the IDE section of build.gradle.kts (S8-03)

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
    // P-92: a warning in a compiler module is a build error, so that a new one is noticed (the JVM build has none); the tests use the IR API too
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        compilerOptions.optIn.add("org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI")
        compilerOptions.allWarningsAsErrors.set(true)
    }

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
    // P-98 (ADR-0038): the compiler-shipped extension sources of stdlib/ext, with their own root and index (`gokotlin-ext/`); they are added to a compilation only when imported
    val extSrc = rootProject.file("stdlib/ext")
    val extResources = layout.buildDirectory.dir("generated/ext-resources")
    val syncExt = tasks.register("syncExtResources") {
        inputs.dir(extSrc)
        outputs.dir(extResources)
        doLast {
            val out = extResources.get().asFile.resolve("gokotlin-ext")
            out.deleteRecursively()
            out.mkdirs()
            val kts = extSrc.walkTopDown().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }.toList()
            kts.forEach { f -> f.copyTo(out.resolve(f.relativeTo(extSrc).path), overwrite = true) }
            out.resolve("index.txt").writeText(kts.joinToString("\n") { it.relativeTo(extSrc).invariantSeparatorsPath } + "\n")
        }
    }
    extensions.configure<org.gradle.api.tasks.SourceSetContainer> {
        named("main") { resources.srcDir(syncStdlib.map { stdlibResources }); resources.srcDir(syncExt.map { extResources }) }
    }

    // The tests read the golden case sources (S8-12): declare them so the build cache cannot replay a result from before an edit.
    tasks.named<Test>("test") {
        inputs.files(rootProject.fileTree("tests/golden") { exclude("**/build/**") })
            .withPropertyName("goldenCases").withPathSensitivity(PathSensitivity.RELATIVE)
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
project(":compiler:goast") {
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach { compilerOptions.allWarningsAsErrors.set(true) }
}
project(":compiler:backend") {
    // the IR lowerings build and read IR by hand: the IR construction API is unsafe by design, and two deprecated symbol reads of annotation calls are kept
    // (GoCalls.goAlias, GoOverloadsLowering). One opt-in per module instead of one per use (P-92).
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        compilerOptions.optIn.addAll(
            "org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI",
            "org.jetbrains.kotlin.DeprecatedCompilerApi",
        )
        compilerOptions.allWarningsAsErrors.set(true)
    }
    dependencies {
        "implementation"(project(":compiler:goast"))
        "implementation"(project(":compiler:frontend-bridge"))
        "implementation"(rootProject.libs.kotlin.compiler)
    }
}
project(":compiler:driver") {
    // P-92: warnings are errors; the tests build IR too (the IR construction opt-in, as in backend)
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        compilerOptions.optIn.add("org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI")
        compilerOptions.allWarningsAsErrors.set(true)
    }
    // LocalReplaces.kt (P-04) is shared with gradle-plugin/, which cannot depend on the driver: that plugin build compiles the same directory
    extensions.configure<KotlinJvmProjectExtension> { sourceSets.getByName("main").kotlin.srcDir("src/shared/kotlin") }
    // P-198e: the Go source of gokt-relocate (the copy of a cached library's Go into a program's gen/), built on first use into the library cache (Relocate.kt);
    // its module and tests stay in src/main/go/relocate (`GOWORK=off go vet ./... && go test ./...` there)
    tasks.named<ProcessResources>("processResources") {
        from("src/main/go/relocate") { include("main.go"); into("gokotlin/driver/relocate") }
    }

    // `:stdlib:checkStdlibExt` runs this (P-98, ADR-0038): every extension of stdlib/ext analyses with the stubs of its Go packages and is all-inline
    tasks.register<Test>("checkStdlibExt") {
        group = "verification"
        description = "Analyses every stdlib/ext extension with the binding stubs of its Go packages (zero errors) and checks the all-inline rule"
        val test = tasks.named<Test>("test").get()
        testClassesDirs = test.testClassesDirs
        classpath = test.classpath
        useJUnitPlatform()
        filter { includeTestsMatching("gokotlin.driver.StdlibExtCheckTest") }
        inputs.dir(rootProject.file("stdlib/ext"))
        outputs.upToDateWhen { false } // the Go toolchain is an input
    }

    // P-249: the warm-compiler leak check compiles golden cases 8 times in one JVM (~40 s), so it is not part of `test` / `check`.
    // `./gradlew :compiler:driver:leakTest`; `releaseDryRun` runs it.
    tasks.register<Test>("leakTest") {
        group = "verification"
        description = "Compiles golden cases repeatedly in one JVM and fails when the retained heap grows per round (warm compiler leak, P-249)"
        val test = tasks.named<Test>("test").get()
        testClassesDirs = test.testClassesDirs
        classpath = test.classpath
        useJUnitPlatform()
        filter { includeTestsMatching("gokotlin.driver.WarmHeapTest") }
        outputs.upToDateWhen { false }
    }

    // P-260: the Go binding stubs of the tests (NativeStubs: GoCallsTest, LineCoverageTest, StdlibExtCheckTest of checkStdlibExt, the stubgen tests, ...) come from the
    // native gokt of this checkout, the only binder and stub generator: every test task gets it as GOKT_NATIVE
    tasks.withType<Test>().configureEach {
        val native = rootProject.tasks.named<Exec>("nativeGokt")
        dependsOn(native)
        environment("GOKT_NATIVE", native.get().outputs.files.singleFile.absolutePath)
    }

    // The tests read the golden and debug case sources (S8-12): declare them so the build cache cannot replay a result from before an edit.
    tasks.named<Test>("test") {
        filter { excludeTestsMatching("gokotlin.driver.WarmHeapTest") } // leakTest (P-249)
        inputs.files(rootProject.fileTree("tests/golden") { exclude("**/build/**") })
            .withPropertyName("goldenCases").withPathSensitivity(PathSensitivity.RELATIVE)
        inputs.files(rootProject.fileTree("tests/debug") { exclude("**/build/**") })
            .withPropertyName("debugCases").withPathSensitivity(PathSensitivity.RELATIVE)
    }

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
    dependencies {
        "implementation"(project(":compiler:driver"))
        // P-253: NativeSourceScanTest compares the launcher's source scan with SourceNames
        "testImplementation"(project(":compiler:frontend-bridge"))
    }

    // the versions of this build (BuildInfo: --version, the gokt-bind version). `gokt init` and its scaffold are the native gokt's since P-252d (launcher/src/main/resources/init)
    val buildPropsDir = layout.buildDirectory.dir("generated/build-properties")
    val buildProps = tasks.register("buildProperties") {
        val props = "version=$goktVersion\nkotlin=${rootProject.libs.versions.kotlin.get()}\ngo=1.26\n"
        inputs.property("buildProperties", props)
        outputs.dir(buildPropsDir)
        doLast { buildPropsDir.get().asFile.also { it.mkdirs() }.resolve("gokt-build.properties").writeText(props) }
    }
    extensions.configure<org.gradle.api.tasks.SourceSetContainer> { named("main") { resources.srcDir(buildProps.map { buildPropsDir }) } }

    // P-51 (ADR-0033 amendment): the classpath manifest the native `gokt` launcher fetches next to the cli jar instead of resolving POMs. One line per jar of the runtime
    // classpath, in classpath order: `<repo> <group> <artifact> <version> <sha256>`; repo is `jitpack` (the gokotlin modules) or `central`. Published as the entry `classpath.txt`
    // of cli-<v>-classpath.jar (P-85): JitPack serves jars, POMs and .module files only, a published .txt was dropped (v0.2.0-alpha.3).
    val classpathManifest = tasks.register("classpathManifest") {
        val out = layout.buildDirectory.file("generated/classpath/cli-$goktVersion-classpath.txt")
        val runtime = configurations.named("runtimeClasspath")
        val cliJar = tasks.named<org.gradle.jvm.tasks.Jar>("jar")
        val artifacts = runtime.flatMap { it.incoming.artifacts.resolvedArtifacts }
        dependsOn(cliJar)
        inputs.files(runtime)
        inputs.files(cliJar)
        outputs.file(out)
        doLast {
            fun sha256(f: java.io.File) = java.security.MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }
            val group = "com.github.CaspianVahagn.gokotlin"
            val sb = StringBuilder("# gokotlin cli runtime classpath (P-51): <repo> <group> <artifact> <version> <sha256>, in classpath order\n")
            sb.append("jitpack $group cli $goktVersion ${sha256(cliJar.get().archiveFile.get().asFile)}\n")
            for (a in artifacts.get()) {
                if (!a.file.name.endsWith(".jar")) continue
                when (val id = a.id.componentIdentifier) {
                    is org.gradle.api.artifacts.component.ProjectComponentIdentifier ->
                        sb.append("jitpack $group ${id.projectPath.removePrefix(":").replace(':', '-')} $goktVersion ${sha256(a.file)}\n")
                    is org.gradle.api.artifacts.component.ModuleComponentIdentifier ->
                        sb.append("central ${id.group} ${id.module} ${id.version} ${sha256(a.file)}\n")
                    else -> error("classpathManifest: unexpected component ${a.id.componentIdentifier}")
                }
            }
            out.get().asFile.also { it.parentFile.mkdirs() }.writeText(sb.toString())
        }
    }
    tasks.register<org.gradle.api.tasks.bundling.Jar>("classpathManifestJar") {
        description = "cli-<v>-classpath.jar: the classpath manifest as the entry classpath.txt (what JitPack serves and the native gokt downloads)"
        from(classpathManifest) { rename { "classpath.txt" } }
        destinationDirectory = layout.buildDirectory.dir("generated/classpath")
        archiveFileName = "cli-$goktVersion-classpath.jar"
        isPreserveFileTimestamps = false
        isReproducibleFileOrder = true
    }
}
// ---- Publishing (S8-10, ADR-0028, docs/release.md) ----
// JitPack builds the git tag and serves `com.github.CaspianVahagn.gokotlin:<module>:X.Y.Z` (the tag, no `v` since ADR-0037). The Gradle plugin is its own build (gradle-plugin/, same coordinates).
// `./gradlew publishToMavenLocal -x test` is the whole JitPack build (jitpack.yml); it needs a JDK 25 and no Go. The dry run is scripts/release-dry-run.sh (`./gradlew releaseDryRun`).
val publishedModules = mapOf(
    ":compiler:goast" to "Go AST model and printer of the gokotlin compiler",
    ":compiler:frontend-bridge" to "The only module that touches the Kotlin compiler (FIR) internals; also carries the gokotlin stdlib sources",
    ":compiler:backend" to "gokotlin IR lowerings and the IR to Go AST translation",
    ":compiler:driver" to "Compiler driver: wires frontend and backend, writes the .go files",
    ":cli" to "The gokt command (build, run, stubs, init, debug); its runtime classpath is the toolchain of the gokotlin Gradle plugin",
)
publishedModules.forEach { (path, text) ->
    project(path) {
        apply(plugin = "maven-publish")
        extensions.configure<PublishingExtension> {
            publications.create<MavenPublication>("maven") {
                from(components["java"])
                if (path == ":cli") { // the launcher's classpath manifest (P-51)
                    artifact(tasks.named("classpathManifestJar")) { classifier = "classpath" }
                }
                groupId = "com.github.CaspianVahagn.gokotlin"
                artifactId = path.removePrefix(":").replace(':', '-')
                pom {
                    name = "gokotlin ${artifactId}"
                    description = text
                    url = "https://github.com/CaspianVahagn/gokotlin"
                    licenses { license { name = "The Apache License, Version 2.0"; url = "https://www.apache.org/licenses/LICENSE-2.0.txt"; distribution = "repo" } }
                    scm { url = "https://github.com/CaspianVahagn/gokotlin"; connection = "scm:git:https://github.com/CaspianVahagn/gokotlin.git" }
                }
            }
        }
    }
}
tasks.register("publishToMavenLocal") {
    group = "publishing"
    description = "Publishes every JVM artifact (compiler modules, cli, and the included gradle-plugin build) to mavenLocal under the JitPack coordinates"
    dependsOn(publishedModules.keys.map { "$it:publishToMavenLocal" })
    dependsOn(gradle.includedBuild("gradle-plugin").task(":publishToMavenLocal"))
}
tasks.register<Exec>("releaseDryRun") {
    group = "publishing"
    description = "Release dry run without credentials: mavenLocal + a temporary Go proxy + a gokt init scaffold that builds and runs from them (scripts/release-dry-run.sh, -PdryVersion=0.0.0-dry.1: the Maven version; the Go version v0.0.0-dry.1 follows)"
    dependsOn(":cli:installDist", ":compiler:driver:leakTest") // leakTest: P-249
    workingDir = rootProject.projectDir
    environment("JAVA_HOME", System.getProperty("java.home"))
    commandLine("bash", "scripts/release-dry-run.sh", providers.gradleProperty("dryVersion").orElse("0.0.0-dry.1").get())
}

project(":tests:runner") {
    dependencies {
        "implementation"(project(":compiler:driver"))
        "implementation"(project(":compiler:frontend-bridge")) // P-198b: the header stage analyses the program with the library header (FrontendBridge only, no compiler internals)
        "implementation"(project(":compiler:backend")) // P-198d / P-198c: the demand (LibraryDemand) of the library-mode cases and of the header program stage
        "implementation"(project(":cli")) // the e2e runner calls the `gokt build` API (S5-10)
    }

    // P-690: a full golden run is split over processes, by default as many as processors and free memory allow (GoldenShards); `-PgoldenJobs=1` is the run in one process
    val goldenJobs = providers.gradleProperty("goldenJobs").orNull?.let { listOf("--jobs", it) } ?: emptyList()

    // goldenTest (S0-06): `./gradlew goldenTest [-Pcase=<name>] [-PupdateGolden]`; spec 07#golden-case-flow
    val goldenTest = tasks.register<JavaExec>("goldenTest") {
        group = "verification"
        description = "Runs every tests/golden and tests/debug case (Delve stage skipped without dlv): compile, gofmt, vet, golden .go, go run, stdout (-Pcase=<name>, -PupdateGolden)"
        val sourceSets = project.extensions.getByType<org.gradle.api.tasks.SourceSetContainer>()
        classpath = sourceSets["main"].runtimeClasspath
        mainClass.set("gokotlin.tests.GoldenRunnerKt")
        workingDir = rootProject.projectDir
        val case = providers.gradleProperty("case").orNull
        // P-260: the stubs of the cases that name Go packages are the native gokt's (its hidden bind-stubs, NativeBind.kt of the runner)
        val native = rootProject.tasks.named<Exec>("nativeGokt")
        dependsOn(native)
        environment("GOKT_NATIVE", native.get().outputs.files.singleFile.absolutePath)
        args = listOf("--golden", "tests/golden", "--golden", "tests/debug", "--work", "build/golden", "--rt", "rt") +
            (if (!case.isNullOrBlank()) listOf("--case", case) else emptyList()) +
            (if (providers.gradleProperty("updateGolden").isPresent) listOf("--update-golden") else emptyList()) + goldenJobs
        // the IDE modules of S8-04 put Gradle output below the case directories
        inputs.files(rootProject.fileTree("tests/golden") { exclude("**/build/**") })
        inputs.files(rootProject.fileTree("tests/debug") { exclude("**/build/**") })
        inputs.dir(rootProject.file("stdlib/src"))
        inputs.dir(rootProject.file("stdlib/ext"))
        outputs.upToDateWhen { false } // always run: the Go toolchain and rt are inputs too
    }
    tasks.named("check") { dependsOn(goldenTest) }

    // goldenProdTest (P-401, ADR-0057 "Gate"): every tests/golden and tests/debug case compiled as `gokt build --prod` (the closed world of its files) must behave as in dev:
    // the same diagnostics and the same run output (.out / .panic / .test); the expected .go of a `.prod` case is compared too. Part of `check`, not of `goldenTest`.
    val goldenProdTest = tasks.register<JavaExec>("goldenProdTest") {
        group = "verification"
        description = "Builds every tests/golden and tests/debug case with the closed world of gokt build --prod and compares its behaviour with the dev expectations (-Pcase=<name>)"
        val sourceSets = project.extensions.getByType<org.gradle.api.tasks.SourceSetContainer>()
        classpath = sourceSets["main"].runtimeClasspath
        mainClass.set("gokotlin.tests.GoldenRunnerKt")
        workingDir = rootProject.projectDir
        val case = providers.gradleProperty("case").orNull
        val native = rootProject.tasks.named<Exec>("nativeGokt")
        dependsOn(native)
        environment("GOKT_NATIVE", native.get().outputs.files.singleFile.absolutePath)
        args = listOf("--golden", "tests/golden", "--golden", "tests/debug", "--work", "build/golden-prod", "--rt", "rt", "--prod") +
            (if (!case.isNullOrBlank()) listOf("--case", case) else emptyList()) + goldenJobs
        inputs.files(rootProject.fileTree("tests/golden") { exclude("**/build/**") })
        inputs.files(rootProject.fileTree("tests/debug") { exclude("**/build/**") })
        inputs.dir(rootProject.file("stdlib/src"))
        inputs.dir(rootProject.file("stdlib/ext"))
        outputs.upToDateWhen { false }
    }
    tasks.named("check") { dependsOn(goldenProdTest) }

    // P-797: generated programs compared with JVM Kotlin: `./gradlew compareJvm [-Pseed=1] [-Pprograms=1000] [-Pfrom=0] [-Ponly=3,17] [-PreduceFindings] [-PupdateKnown]` (docs/release.md)
    tasks.register<JavaExec>("compareJvm") {
        group = "verification"
        description = "Compares generated programs with JVM Kotlin, normal and --prod; fails for a difference that tests/compare does not list (-Pseed, -Pprograms, -Pfrom, -Ponly, -PreduceFindings, -PupdateKnown)"
        classpath = project.extensions.getByType<org.gradle.api.tasks.SourceSetContainer>()["main"].runtimeClasspath
        mainClass.set("gokotlin.tests.compare.CompareJvmKt")
        workingDir = rootProject.projectDir
        jvmArgs("-Xmx1g", "-Xss16m")
        args = listOf("--work", "build/compare-jvm", "--rt", "rt", "--known", "tests/compare") +
            listOf("seed", "programs", "from", "only").flatMap { p -> providers.gradleProperty(p).orNull?.let { listOf("--$p", it) } ?: emptyList() } +
            (if (providers.gradleProperty("reduceFindings").isPresent) listOf("--reduce") else emptyList()) + (if (providers.gradleProperty("updateKnown").isPresent) listOf("--update-known") else emptyList())
        outputs.upToDateWhen { false }
    }

    // P-252c: `gokt build` / `gokt run` of the runner run the native gokt of this checkout, which compiles its requests in the runner's JVM; the toolchain it fingerprints
    // and reads the request format from is the distribution of installDist (built from the same sources)
    fun JavaExec.nativeGokt() {
        val native = rootProject.tasks.named<Exec>("nativeGokt")
        dependsOn(native, ":cli:installDist")
        environment("GOKT_NATIVE", native.get().outputs.files.singleFile.absolutePath)
        environment("GOKT_AOT", "off")
        val lib = project(":cli").layout.buildDirectory.dir("install/gokt/lib")
        jvmArgumentProviders.add(CommandLineArgumentProvider {
            listOf("-Dgokt.toolchain=" + (lib.get().asFile.listFiles { f -> f.name.endsWith(".jar") } ?: emptyArray()).sortedBy { it.name }.joinToString(File.pathSeparator) { it.absolutePath })
        })
    }

    // e2eTest (S5-10): `./gradlew e2eTest [-Pcase=<project>]`; every tests/e2e/<name>/ is built with gokt and tested; offline (GOPROXY=off)
    tasks.register<JavaExec>("e2eTest") {
        group = "verification"
        description = "Builds and runs the Go-module projects of tests/e2e with gokt (-Pcase=<name>): go test -race ./... or stdout vs expected.out; SKIP when a Go module is not cached"
        val sourceSets = project.extensions.getByType<org.gradle.api.tasks.SourceSetContainer>()
        classpath = sourceSets["main"].runtimeClasspath
        mainClass.set("gokotlin.tests.E2eRunnerKt")
        workingDir = rootProject.projectDir
        environment("GOPROXY", "off")
        nativeGokt()
        val case = providers.gradleProperty("case").orNull
        args = listOf("--e2e", "tests/e2e", "--bind", "bind") + (if (!case.isNullOrBlank()) listOf("--case", case) else emptyList())
        inputs.dir(rootProject.file("tests/e2e"))
        inputs.dir(rootProject.file("stdlib/src"))
        inputs.dir(rootProject.file("stdlib/ext"))
        outputs.upToDateWhen { false }
    }

    // interopTest (P-37, ADR-0030): the Go consumers of Kotlin libraries in tests/interop/<name>/ (Kotlin sources, go.mod, a Go _test.go that imports <module>/gen/<pkg>);
    // built in export mode (--export-check: an exported overload or a numbered exported name is an error), then `go test -race ./...`; a second build must give a byte-identical gen/
    val interopTest = tasks.register<JavaExec>("interopTest") {
        group = "verification"
        description = "Builds the Kotlin libraries of tests/interop in export mode and runs their Go consumers (go test -race ./...), plus the determinism check (-Pcase=<name>)"
        val sourceSets = project.extensions.getByType<org.gradle.api.tasks.SourceSetContainer>()
        classpath = sourceSets["main"].runtimeClasspath
        mainClass.set("gokotlin.tests.E2eRunnerKt")
        workingDir = rootProject.projectDir
        environment("GOPROXY", "off")
        nativeGokt()
        val case = providers.gradleProperty("case").orNull
        args = listOf("--e2e", "tests/interop", "--bind", "bind", "--export-check", "--determinism") + (if (!case.isNullOrBlank()) listOf("--case", case) else emptyList())
        inputs.dir(rootProject.file("tests/interop"))
        inputs.dir(rootProject.file("stdlib/src"))
        inputs.dir(rootProject.file("stdlib/ext"))
        outputs.upToDateWhen { false }
    }
    tasks.named("check") { dependsOn(interopTest) }
}

// `./gradlew interopTest` at the root
tasks.register("interopTest") {
    group = "verification"
    description = "Alias of :tests:runner:interopTest"
    dependsOn(":tests:runner:interopTest")
}

// `./gradlew e2eTest` at the root
tasks.register("e2eTest") {
    group = "verification"
    description = "Alias of :tests:runner:e2eTest"
    dependsOn(":tests:runner:e2eTest")
}

// ---- IDE analysis modules (S8-03, ADR-0010, docs/ide.md) ----
// IntelliJ imports these as Kotlin modules whose ONLY stdlib is stdlib/src (package kotlin) and whose `go.*` packages are the generated binding stubs.
// They are analysis-only: their compile/jar/process tasks are disabled unless `-PideProbe` is given, so `build` / `check` do no work for them.
// The model itself is the gokotlin Gradle plugin (S8-06, gradle-plugin/, ADR-0026); this section only points it at the repository's own toolchain.
//
//   ./gradlew ideStubs                                   writes the binding stubs of every module (re-run after changing `import go.*` lines, then sync)
//   ./gradlew -PideProbe :ide-e2e-io_writer:compileKotlin    probe: the Kotlin Gradle plugin analyses the module with the same arguments as the IDE; only the
//                                                        `e: file:` lines matter (the JVM backend then fails on the stdlib sources, which is expected)
//   ./gradlew goktRun [-Pproject=tests/e2e/io_writer] [-Pargs="a b"]   `gokt run` for a project directory (the IDE run configuration of docs/ide.md)
@Suppress("UNCHECKED_CAST")
val ideModules = gradle.extra["gokt.ideModules"] as List<String>
val ideStdlibSrc = rootProject.file("stdlib/src")
val ideGokt = rootProject.file("cli/build/install/gokt/bin/gokt-jvm") // :cli:installDist

/** The cases of `tests/golden` / `tests/debug` (one module each, S8-04) share one stubs directory per kind: the `go.*` stubs of every case together. */
fun Project.ideCaseKind(): String? = listOf("golden", "debug").firstOrNull { name.startsWith("ide-$it-") }

configure((ideModules.map { ":$it" } + ":stdlib").map { project(it) }) {
    apply(plugin = "io.github.caspianvahagn.gokotlin")
    extensions.configure<KotlinJvmProjectExtension> { jvmToolchain(rootProject.libs.versions.jdk.get().toInt()) }
    extensions.configure<gokotlin.gradle.GokotlinExtension> {
        goktHome = rootProject.file("cli/build/install/gokt")
        bindDir = rootProject.file("bind")
        stdlibDir = ideStdlibSrc // the repository's own stdlib sources, not the copy inside the toolchain jar
        runTasks = false // the root goktRun / goktDebug (-Pproject=...) run a project; a task per module would make `./gradlew goktRun` run them all
        when {
            path == ":stdlib" -> { sourceDir = ideStdlibSrc; addStubs = false; addStdlib = false }
            // the cases all live in one directory per case and share the stubs of their kind; they are loose sources (no go.mod), so the plugin adds no run tasks
            ideCaseKind() != null -> { sourceDir = projectDir; stubsDir = rootProject.file("build/gokt/ide/ide-${ideCaseKind()}/bindings") }
        }
    }
    // the plugin runs the installed gokt
    tasks.withType<gokotlin.gradle.GoktCommandTask>().configureEach { dependsOn(":cli:installDist") }
    // IntelliJ's Gradle sync asks every project for this task (the Kotlin build-script model); these modules have no build script of their own, so without it
    // every sync failed once per module ("Task 'prepareKotlinBuildScriptModel' not found in project ':ide-e2e-json'")
    if (tasks.findByName("prepareKotlinBuildScriptModel") == null) tasks.register("prepareKotlinBuildScriptModel")
}
// the golden and debug cases share one stubs directory per kind (every case module reads it): one `gokt stubs --sources` run each
listOf("golden", "debug").forEach { kind ->
    tasks.register<Exec>("ideStubs${kind.replaceFirstChar { it.uppercase() }}") {
        group = "ide"
        description = "Writes the Go binding stubs of all tests/$kind cases into build/gokt/ide/ide-$kind/bindings"
        dependsOn(":cli:installDist")
        environment("JAVA_HOME", System.getProperty("java.home"))
        workingDir = rootProject.projectDir
        commandLine(ideGokt, "stubs", "--sources", "tests/$kind", "--work", "build/gokt/ide/ide-$kind")
        standardOutput = java.io.ByteArrayOutputStream() // the stubs directory, not interesting
    }
}
tasks.register("ideStubs") {
    group = "ide"
    description = "Writes the Go binding stubs of all IDE modules (docs/ide.md); sync Gradle afterwards"
    dependsOn(ideModules.filter { n -> listOf("golden", "debug").none { n.startsWith("ide-$it-") } }.map { ":$it:goktStubs" } +
        listOf("golden", "debug").filter { k -> ideModules.any { it.startsWith("ide-$k-") } }.map { "ideStubs${it.replaceFirstChar { c -> c.uppercase() }}" })
}

tasks.register<Exec>("goktRun") {
    group = "application"
    description = "gokt run in a project directory: -Pproject=tests/e2e/io_writer (default), -Pargs=\"a b\""
    dependsOn(":cli:installDist")
    environment("JAVA_HOME", System.getProperty("java.home"))
    workingDir = rootProject.file(providers.gradleProperty("project").orElse("tests/e2e/io_writer").get())
    commandLine(listOf(ideGokt.path, "run") + (providers.gradleProperty("args").orNull?.split(' ')?.filter { it.isNotBlank() }?.let { listOf("--") + it } ?: emptyList()))
    standardInput = System.`in`
}

// `gokt debug` in a project directory (S8-08): headless Delve on -Plisten (default 127.0.0.1:2345), -Pbreak="Main.kt:20 Other.kt:7"; then attach a Go Remote configuration
tasks.register<Exec>("goktDebug") {
    group = "application"
    description = "gokt debug in a project directory: -Pproject=tests/e2e/io_writer (default), -Pbreak=\"Main.kt:20\", -Plisten=127.0.0.1:2345"
    dependsOn(":cli:installDist")
    environment("JAVA_HOME", System.getProperty("java.home"))
    workingDir = rootProject.file(providers.gradleProperty("project").orElse("tests/e2e/io_writer").get())
    val breaks = providers.gradleProperty("break").orNull?.split(' ')?.filter { it.isNotBlank() }.orEmpty().flatMap { listOf("--break", it) }
    commandLine(listOf(ideGokt.path, "debug", "--listen", providers.gradleProperty("listen").orElse("127.0.0.1:2345").get()) + breaks)
    standardInput = System.`in`
}

// ---- P-51 native launcher (ADR-0033) -------------------------------------------------------------------------------------------------------------------------------
// `launcher/` is the gokotlin source of the native `gokt`, `gokt/` its generated Go module (committed, tag gokt/vX.Y.Z). The gate fails when gokt/ is stale.
tasks.register<Exec>("launcherSync") {
    group = "build"
    description = "Regenerates launcher/src/main/kotlin/{Build,Resources}.kt and the committed Go module gokt/ from launcher/ (scripts/launcher-sync.sh)"
    dependsOn(":cli:installDist")
    workingDir = rootProject.projectDir
    environment("JAVA_HOME", System.getProperty("java.home"))
    commandLine("bash", "scripts/launcher-sync.sh")
}
// P-252d: the native gokt of this checkout, which `gokt-jvm init|add|clean` run; the cli tests get it as GOKT_NATIVE (an installed gokt-jvm of the checkout builds the same file itself)
val nativeGokt = tasks.register<Exec>("nativeGokt") {
    group = "build"
    description = "Builds the native gokt of this checkout (gokt/, kept current by launcherSync) into build/gokt-native"
    val bin = layout.buildDirectory.file("gokt-native/" + if (System.getProperty("os.name").lowercase().startsWith("windows")) "gokt.exe" else "gokt")
    inputs.dir(rootProject.file("gokt")).withPropertyName("module")
    inputs.dir(rootProject.file("rt")).withPropertyName("rt")
    inputs.file(rootProject.file("go.work")).withPropertyName("goWork")
    outputs.file(bin)
    workingDir = rootProject.projectDir
    // the checkout's go.work resolves rt; a GOWORK=off or GOFLAGS=-mod=mod of the caller would break that
    environment("GOWORK", "")
    environment("GOFLAGS", "")
    commandLine("go", "build", "-o", bin.get().asFile.absolutePath, "./gokt")
}
tasks.register<Exec>("launcherCheck") {
    group = "verification"
    description = "The gate of the native launcher: gokt/ is up to date, vets, builds; the launcher's tests; init and add as in launcher/testdata/scaffold.txt, build/run/bind equal the JVM CLI; the downloads from a local mirror (scripts/check-launcher.sh)"
    dependsOn(":cli:installDist", ":cli:classpathManifestJar")
    workingDir = rootProject.projectDir
    environment("JAVA_HOME", System.getProperty("java.home"))
    commandLine("bash", "scripts/check-launcher.sh")
    inputs.dir(rootProject.file("launcher/src"))
    inputs.dir(rootProject.file("launcher/testdata"))
    inputs.dir(rootProject.file("gokt"))
    inputs.dir(rootProject.file("scripts"))
    outputs.upToDateWhen { false } // the Go toolchain and the machine's JDK are inputs too
}
project(":tests:runner").tasks.named("check") { dependsOn(rootProject.tasks.named("launcherCheck")) }
