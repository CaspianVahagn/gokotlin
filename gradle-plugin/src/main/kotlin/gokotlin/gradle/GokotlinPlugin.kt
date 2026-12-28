package gokotlin.gradle

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import gokotlin.driver.ConfigException
import gokotlin.driver.ProjectConfig
import org.gradle.api.file.SourceDirectorySet
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinBasePlugin
import java.io.File
import java.util.Properties

/** The Kotlin Gradle plugin must be the version of the compiler that `gokt` embeds (ADR-0001); anything else analyses with a different frontend than the build uses. */
internal fun checkKotlinVersion(applied: String?, pinned: String, pluginVersion: String, projectPath: String) {
    if (applied == pinned) return
    throw GradleException(
        "gokotlin $pluginVersion needs the Kotlin Gradle plugin $pinned (the version of the compiler that gokt embeds), but $projectPath has ${applied ?: "none"}. " +
            "Remove `kotlin(\"jvm\") version ...` from the plugins block (the gokotlin plugin applies Kotlin itself) or change it to $pinned.",
    )
}

internal const val PLUGIN_ID = "io.github.caspianvahagn.gokotlin"

/**
 * The arguments of the analysis (ADR-0010), with the language switches of compiler/frontend-bridge `Session.kt`: the IDE model and the probe use them. `FullValueClasses`: a
 * `value class` without `@JvmInline` (the dialect: a named Go type of its property, S3-14) is a JVM-platform error otherwise. `IntrinsicConstEvaluation` off (P-514): else
 * the analysis accepts a `const val` that gokt refuses.
 */
private val ANALYSIS_ARGUMENTS = listOf(
    "-Xstdlib-compilation", "-Xallow-kotlin-package", "-Xdont-warn-on-error-suppression",
    "-XXLanguage:+FullValueClasses", "-XXLanguage:-IntrinsicConstEvaluation",
)

/** The tasks that run `gokt` and end by themselves, by name (P-761). */
private val COMMAND_TASKS = listOf("goktStubs", "goktBuild", "goktBuildProd", "goktTest", "goktApiDump", "goktApiCheck", "goktExport", "goktExportCheck")

/**
 * The `path:` libraries of [project] that are gokotlin projects of the same Gradle build (P-189): the library's source root (canonical) -> the path of its project, sorted by root.
 *
 * A library qualifies when a project of the build other than [project] has the library's directory as its project directory, applies this plugin, and has the library's
 * `source` as its source directory: then that directory is a Kotlin source root of the library's own module. A library with `path:` entries of its own is left out (gokt
 * reports it, ADR-0045 #3; a project dependency could be a cycle), so is a library outside the build. The library project is evaluated first (`evaluationDependsOn`): in a
 * build whose root is the program, the library below it is otherwise configured after the root. [libraries] are (directory, source root) pairs of `gokt.yaml`; an invalid
 * `gokt.yaml` gives no projects here and fails where it did before.
 */
internal fun libraryProjects(project: Project, libraries: () -> List<Pair<java.nio.file.Path, File>>): Map<File, String> {
    val entries = try { libraries() } catch (e: GradleException) { return emptyMap() }
    val out = java.util.TreeMap<File, String>()
    for ((dir, source) in entries) {
        val libDir = dir.toFile().canonicalFile
        val other = project.rootProject.allprojects.firstOrNull { it != project && it.projectDir.canonicalFile == libDir } ?: continue
        val config = try { ProjectConfig.load(dir) } catch (e: ConfigException) { continue }
        if (config.dependencies.any { it.path != null }) continue
        project.evaluationDependsOn(other.path)
        if (!other.pluginManager.hasPlugin(PLUGIN_ID) && !other.plugins.hasPlugin(GokotlinPlugin::class.java)) continue
        // the library's own source directory, as its module has it (gokt.yaml `source` when this plugin's extension is not readable, e.g. another class loader)
        val own = try { (other.extensions.findByName("gokotlin") as? GokotlinExtension)?.sourceDir?.orNull?.asFile } catch (e: GradleException) { null } ?: source
        if (own.canonicalFile != source.canonicalFile) continue
        out[source.canonicalFile] = other.path
    }
    return out
}

/**
 * `id("io.github.caspianvahagn.gokotlin")` (S8-06, ADR-0010, ADR-0026).
 *
 * 1. The IDE analysis model: the Kotlin Gradle plugin analyses `src/main/kotlin` with gokotlin's stdlib sources as the only stdlib and the generated `go.*` stubs as a
 *    generated source root (compiler arguments of `Session.kt`); the JVM compile tasks are disabled (`-PideProbe` re-enables them for a probe). The gokotlin libraries of
 *    `dependencies:` are more source roots, except one that is a project of this build: that one is a project dependency ([libraryProjects], P-169, P-189).
 * 2. Tasks `goktStubs`, `goktBuild`, `goktRun`, `goktTest`, `goktDebug` for a project with a `go.mod`: the native `gokt` (`goktNative`) runs the command and the toolchain
 *    compiles its requests in the compiler daemon of the user (P-254, `gokt serve`), which the shell and the other Gradle daemons share.
 * 3. `goktTasks` (P-102c): all tasks as JSON for the native launcher.
 * 4. Several gokotlin projects in one build (P-169, P-170): each applies the plugin, the root declares it once (`apply false`); `goktRun` / `goktDebug` selected by name run only
 *    the program that is meant ([ProgramSelection]) and never two at once ([GoktTerminal]). `goktSync` (P-101): `goktStdlib` + `goktStubs` + `goktBuild` (+ `goktApiCheck` when `api.txt` exists), the one task that brings a project up to date; the IntelliJ plugin runs it after a Gradle sync.
 *
 * No Kotlin compiler internals: only the Kotlin Gradle plugin's public API.
 */
class GokotlinPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val meta = Properties().also { p -> GokotlinPlugin::class.java.getResourceAsStream("/gokotlin-plugin.properties")!!.use(p::load) }
        val pluginVersion = meta.getProperty("version")
        val pinnedKotlin = meta.getProperty("kotlin")

        project.pluginManager.apply("org.jetbrains.kotlin.jvm")
        val kgp = project.plugins.withType(KotlinBasePlugin::class.java).firstOrNull()
        checkKotlinVersion(kgp?.pluginVersion, pinnedKotlin, pluginVersion, project.path)

        val ext = project.extensions.create("gokotlin", GokotlinExtension::class.java)
        val layout = project.layout
        fun env(name: String) = project.providers.environmentVariable(name)
        ext.version.convention(pluginVersion)
        ext.goktHome.convention(project.providers.gradleProperty("gokt.home").orElse(env("GOKT_HOME")).map { layout.projectDirectory.dir(it) })
        ext.bindDir.convention(project.providers.gradleProperty("gokt.bindDir").orElse(env("GOKT_BIND_DIR")).map { layout.projectDirectory.dir(it) })
        // gokt.yaml is the one home of the project settings (P-03, ADR-0026 amendment): the CLI and these tasks read the same file; a changed file is an input of the configuration
        val configText = project.providers.fileContents(layout.projectDirectory.file(ProjectConfig.FILE)).asText.orElse("")
        val projectConfig = configText.map { text -> try { ProjectConfig.parse(text) } catch (e: ConfigException) { throw GradleException(e.message!!, e) } }
        ext.sourceDir.convention(projectConfig.map { layout.projectDirectory.dir(it.source) })
        ext.apiFile.convention(layout.projectDirectory.file("api.txt"))
        ext.apiStrict.convention(false)
        ext.exportDir.convention(layout.buildDirectory.dir("gokt/module"))
        ext.exportNoLine.convention(false)
        ext.stubsDir.convention(layout.buildDirectory.dir("gokt/bindings"))
        ext.addStubs.convention(true)
        ext.addStdlib.convention(true)
        ext.runTasks.convention(true)
        ext.worker.convention(project.providers.gradleProperty("gokotlin.worker").map { it != "false" }.orElse(true))

        // ---- toolchain: the repository artifact by version, or an installed distribution (development in a checkout)
        val toolchainConfig = project.configurations.create("goktToolchain") { c ->
            c.description = "The gokt compiler (com.github.CaspianVahagn.gokotlin:cli) that the gokt* tasks and the stdlib extraction use"
            c.isCanBeConsumed = false
            c.isCanBeResolved = true
            c.defaultDependencies { deps ->
                if (!ext.goktHome.isPresent) deps.add(project.dependencies.create("com.github.CaspianVahagn.gokotlin:cli:${mavenVersionOf(ext.version.get())}"))
            }
        }
        val toolchain = project.files(toolchainConfig, project.provider {
            // an installed distribution, when there is one; the jars are listed when the task runs (the distribution may be built by an earlier task)
            ext.goktHome.orNull?.let { home -> project.fileTree(home.dir("lib")).matching { it.include("*.jar") }.files.sortedBy { it.name } }.orEmpty()
        })

        val stdlibTask = project.tasks.register("goktStdlib", GoktStdlibTask::class.java) { t ->
            t.group = "gokotlin"
            t.description = "Extracts the gokotlin stdlib sources (package kotlin) from the toolchain: the analysis' only stdlib"
            t.toolchain.from(toolchain)
            t.outputDir.convention(layout.buildDirectory.dir("gokt/stdlib"))
            t.onlyIf { ext.addStdlib.get() && !ext.stdlibDir.isPresent }
        }

        // ---- the analysis model (ADR-0010): arguments of compiler/frontend-bridge Session.kt
        val kotlin = project.extensions.getByType(KotlinJvmProjectExtension::class.java)
        kotlin.compilerOptions.freeCompilerArgs.addAll(ANALYSIS_ARGUMENTS + listOf("-no-stdlib", "-no-reflect", "-no-jdk"))
        // no kotlin-stdlib dependency: the gokotlin stdlib sources are the only one (the Kotlin compiler's own classpaths keep theirs)
        project.configurations.matching { it.name.endsWith("Classpath", ignoreCase = true) && !it.name.startsWith("kotlin") }
            .configureEach { it.exclude(mapOf("group" to "org.jetbrains.kotlin", "module" to "kotlin-stdlib")) }
        val main: SourceDirectorySet = kotlin.sourceSets.getByName("main").kotlin
        main.setSrcDirs(emptyList<Any>())
        main.srcDir(ext.sourceDir)
        // the Kotlin tests (`test` of gokt.yaml, P-45) are analysed with the sources: they see the code they test and `kotlin.test`, which is part of the gokotlin stdlib sources
        main.srcDir(projectConfig.map { layout.projectDirectory.dir(it.testSource).asFile }.map { if (it.isDirectory) listOf(it) else emptyList() })
        // the test fixtures (`src/testFixtures/kotlin`, P-296, ADR-0052) are analysed with the sources too: the tests of every package see them
        main.srcDir(layout.projectDirectory.dir(ProjectConfig.TEST_FIXTURES).asFile.let { f -> project.provider { if (f.isDirectory) listOf(f) else emptyList() } })
        // the gokotlin libraries of `dependencies:` (P-145, ADR-0045): their sources are read-only source roots next to the project's own, as the compiler sees them: the `path:` ones from gokt.yaml
        // (also before the first build), the others (modules in the Go module cache) from the list that `gokt stubs` and `gokt build` write to build/gokt/dependencies.txt
        val projectDirFile = layout.projectDirectory.asFile
        val pathLibraries = projectConfig.map { c ->
            c.dependencies.mapNotNull { d -> d.path }.map { p ->
                val dir = projectDirFile.toPath().resolve(p).normalize()
                val source = try { ProjectConfig.load(dir).source } catch (e: ConfigException) { ProjectConfig.DEFAULT_SOURCE }
                dir to dir.resolve(source).toFile()
            }
        }
        // P-189: a library that is a gokotlin project of this build has its sources as a root of its own module already; a second module with the same root makes IntelliJ see every
        // file twice ("Conflicting overloads" with itself). The consumer depends on that project instead (an IntelliJ module dependency). The probe compiles each project on its own
        // (a project dependency would need the library's JVM classes, which the gokotlin analysis cannot produce), so it keeps the sources as a root: ADR-0045, amendment P-189
        val probe = project.providers.gradleProperty("ideProbe").isPresent
        val buildLibraries = lazy { if (probe) emptyMap() else libraryProjects(project) { pathLibraries.get() } }
        val dependencyRoots = project.provider {
            val listed = projectDirFile.resolve("build/gokt/dependencies.txt").takeIf { it.isFile }?.readLines().orEmpty().filter { it.isNotBlank() }.map { File(it) }
            val owned = buildLibraries.value.keys
            (pathLibraries.get().map { it.second } + listed).distinct().filter { it.isDirectory && it.canonicalFile !in owned }
        }
        main.srcDir(dependencyRoots)
        // P-307 (ADR-0052 amendment): `gokt test` compiles the `src/testFixtures/kotlin` of a `path:` dependency with the tests, so the analysis reads it too (a module of this build has it as its own root)
        main.srcDir(project.provider {
            val owned = buildLibraries.value.keys
            pathLibraries.get().filter { it.second.canonicalFile !in owned }.map { it.first.resolve(ProjectConfig.TEST_FIXTURES).toFile() }.filter { it.isDirectory }.distinct()
        })
        project.afterEvaluate {
            buildLibraries.value.values.forEach { path -> project.dependencies.add("implementation", project.dependencies.project(mapOf("path" to path))) }
        }
        main.srcDir(project.provider { if (ext.addStubs.get()) listOf(ext.stubsDir.get().asFile) else emptyList() })
        main.srcDir(project.provider {
            if (!ext.addStdlib.get()) emptyList() else listOf(if (ext.stdlibDir.isPresent) ext.stdlibDir.get().asFile else stdlibTask.get().outputDir.get().asFile)
        })
        project.extensions.getByType(org.gradle.api.tasks.SourceSetContainer::class.java).forEach { set -> set.java.setSrcDirs(emptyList<Any>()); set.resources.setSrcDirs(emptyList<Any>()) }
        // the resources root of the IDE (P-117): the files `@GoEmbed` embeds; processResources is disabled below, nothing is copied by Gradle
        kotlin.sourceSets.getByName("main").resources.srcDir(layout.projectDirectory.dir(ProjectConfig.RESOURCES))
        project.tasks.configureEach { t ->
            if (!probe && (t.name.startsWith("compile") || t.name == "jar" || t.name == "test" || t.name.startsWith("process"))) t.enabled = false
        }
        // the extracted stdlib is a generated source root: a probe needs it. Without -PideProbe the compile task is disabled and must not pull tasks into `build` / `check`
        if (probe) {
            // P-265: the JVM pipeline of compileKotlin would run Fir2Ir and the JVM backend after the analysis and crash on the missing JVM symbols (`Class kotlin/ranges/ClosedRange is not found`),
            // and Kotlin 2.5.0 has no option that ends it after the frontend (`-Xheader-mode` and `-Xmetadata-klib` still run the backend). The probe's compileKotlin does no work itself; the metadata compiler (frontend and checkers only) analyses the same roots
            val probeTask = project.tasks.register("goktProbe", GoktProbeTask::class.java) { t ->
                t.group = "gokotlin"
                t.description = "The analysis of -PideProbe: Kotlin's metadata compiler over the IDE's source roots; prints `e: file:` diagnostics, fails on an error"
                t.compilerClasspath.from(project.configurations.named("kotlinCompilerClasspath"))
                t.sources.from(main.sourceDirectories)
                t.arguments.set(ANALYSIS_ARGUMENTS + listOf("-Xtarget-platform=JVM", "-nowarn"))
                t.workingDir.set(layout.projectDirectory)
                t.outputDir.set(layout.buildDirectory.dir("gokt/probe"))
                t.dependsOn(stdlibTask)
            }
            project.tasks.matching { it.name == "compileKotlin" }.configureEach { it.dependsOn(probeTask); it.dependsOn(stdlibTask); it.enabled = false }
        }

        // ---- tasks of a gokotlin project (a Go module: go.mod next to the sources)
        if (!layout.projectDirectory.file("go.mod").asFile.isFile) return

        val bind = project.tasks.register("goktBind", GoktBindTask::class.java) { t ->
            t.group = "gokotlin"
            t.description = "Builds gokt-bind (go build from bindDir, else go install github.com/CaspianVahagn/gokotlin/bind@version); needs Go on PATH"
            t.version.convention(ext.version)
            t.subPackage.convention("")
            t.bindDir.convention(ext.bindDir)
            t.binary.convention(layout.buildDirectory.file("gokt/bin/gokt-bind"))
        }
        val apiTool = project.tasks.register("goktApiTool", GoktBindTask::class.java) { t ->
            t.group = "gokotlin"
            t.description = "Builds gokt-api (go build ./cmd/gokt-api from bindDir, else go install github.com/CaspianVahagn/gokotlin/bind/cmd/gokt-api@version) next to gokt-bind; needs Go on PATH"
            t.version.convention(ext.version)
            t.subPackage.convention("cmd/gokt-api")
            t.bindDir.convention(ext.bindDir)
            t.binary.convention(layout.buildDirectory.file("gokt/bin/gokt-api"))
        }
        // P-252c: the native gokt that runs every gokt* command; GOKT_NATIVE names one instead
        val givenNative = env("GOKT_NATIVE")
        val native = project.tasks.register("goktNative", GoktNativeTask::class.java) { t ->
            t.group = "gokotlin"
            t.description = "Provides the native gokt that the gokt* tasks run (go build ./gokt in a checkout, else go install github.com/CaspianVahagn/gokotlin/gokt@version, offline from the module cache first); needs Go on PATH"
            t.version.convention(ext.version)
            t.checkout.convention(project.provider { ext.bindDir.orNull?.asFile?.let(GoktNativeTask::checkoutOf)?.let { layout.projectDirectory.dir(it.absolutePath) } })
            t.checkoutSources.from(project.provider {
                ext.bindDir.orNull?.asFile?.let(GoktNativeTask::checkoutOf)?.let { root ->
                    listOf(project.fileTree(File(root, "gokt")) { it.include("**/*.go", "go.mod", "go.sum") }, project.fileTree(File(root, "rt")) { it.include("**/*.go", "go.mod", "go.sum") }, File(root, "go.work"))
                } ?: emptyList<Any>()
            })
            t.binary.convention(layout.buildDirectory.file("gokt/bin/gokt"))
            t.onlyIf("GOKT_NATIVE does not name a native gokt") { !givenNative.isPresent }
        }
        // the environment that changes what `go list` finds (Q36): inputs of the tasks that bind (P-48)
        val goEnvironmentValue = project.provider {
            listOf("GOFLAGS", "GOTOOLCHAIN", "GOPROXY", "GOKT_BIND_TRANSITIVE", "GOKT_TAGS", "GOKT_IDE_STUBS").joinToString("\n") { "$it=${System.getenv(it).orEmpty()}" }
        }
        val goVersionValue = project.providers.of(GoVersionSource::class.java) {}
        val projectDir = layout.projectDirectory.asFile
        // P-761: one gokt* command task of this project at a time (they share gen/ and build/gokt), output snapshot and build cache included; the other projects run beside it
        val output = project.gradle.sharedServices.registerIfAbsent("gokotlinProject-" + System.identityHashCode(GokotlinPlugin::class.java.classLoader) + project.path, GoktProjectOutput::class.java) {
            it.maxParallelUsages.set(1)
        }
        fun <T : GoktCommandTask> T.wire(command: String, text: String) {
            group = "gokotlin"
            description = text
            usesService(output)
            subcommand.set(command)
            this.toolchain.from(toolchain)
            sources.from(project.provider { project.fileTree(ext.sourceDir) { it.include("**/*.kt") } })
            resources.from(project.provider { project.fileTree(layout.projectDirectory.dir(ProjectConfig.RESOURCES)) })
            goMod.from(layout.projectDirectory.file("go.mod"))
            goSum.from(layout.projectDirectory.file("go.sum"))
            config.from(layout.projectDirectory.file(ProjectConfig.FILE))
            dependencySources.from(project.provider {
                // P-175: and their resources, which the library's `@GoEmbed` declarations embed into the project's gen/
                pathLibraries.get().flatMap { (dir, source) -> listOf<Any>(project.fileTree(source) { it.include("**/*.kt") }, dir.resolve("go.mod").toFile(), dir.resolve(ProjectConfig.FILE).toFile(), project.fileTree(dir.resolve(ProjectConfig.RESOURCES).toFile())) }
            })
            configSource.set(projectConfig.map { it.source })
            sourceRoot.set(project.provider { projectDir.toPath().relativize(ext.sourceDir.get().asFile.toPath()).toString().replace('\\', '/') })
            replaceDigest.set(project.provider { gokotlin.driver.LocalReplaces.digest(projectDir.toPath()) })
            goVersion.set(goVersionValue)
            goEnvironment.set(goEnvironmentValue)
            bindVersion.set(ext.version)
            useWorker.set(ext.worker)
            // P-254: the settings of a compiler daemon that this task starts (the native gokt's GOKT_SERVE_*); unset, the native gokt's defaults
            workerMaxHeap.set(project.providers.gradleProperty("gokotlin.worker.maxHeap"))
            workerIdleMinutes.set(project.providers.gradleProperty("gokotlin.worker.idleMinutes").map { it.toInt() })
            workerRestartAfter.set(project.providers.gradleProperty("gokotlin.worker.restartAfter").map { it.toInt() })
            bindSources.from(project.provider { ext.bindDir.orNull?.let { d -> project.fileTree(d) { it.include("**/*.go", "go.mod", "go.sum") } } ?: emptyList<Any>() })
            bindBinary.convention(bind.flatMap { it.binary })
            nativeBinary.convention(givenNative.map { layout.projectDirectory.file(it) }.orElse(native.flatMap { it.binary }))
            projectRoot.convention(layout.projectDirectory)
            dependsOn(bind, native)
        }
        val stubs = project.tasks.register("goktStubs", GoktStubsTask::class.java) { t ->
            t.wire("bind", "Writes the Go binding stubs (gokt bind) of the sources and tests that the IDE analysis reads from build/gokt/bindings; run before a Gradle sync and after changing an `import go.*`")
            t.stubs.convention(layout.buildDirectory.dir("gokt/bindings"))
            // P-173: `gokt bind` binds the imports of the tests too
            t.testSources.from(project.provider { project.fileTree(layout.projectDirectory.dir(projectConfig.get().testSource)) { it.include("**/*.kt") } })
            t.testSources.from(project.provider { project.fileTree(layout.projectDirectory.dir(ProjectConfig.TEST_FIXTURES)) { it.include("**/*.kt") } })
            t.testSources.from(project.provider { pathLibraries.get().map { lib -> project.fileTree(lib.first.resolve(ProjectConfig.TEST_FIXTURES)) { it.include("**/*.kt") } } })
        }
        if (probe) project.tasks.withType(GoktProbeTask::class.java).configureEach { it.dependsOn(stubs) }
        // P-101: registered here so it exists with runTasks off too; goktBuild / goktApiCheck are added by name when afterEvaluate registers them
        val sync = project.tasks.register("goktSync") { t ->
            t.group = "gokotlin"
            t.description = "Brings the project up to date: goktStdlib, goktStubs, goktBuild (and goktApiCheck when api.txt exists); run after a version bump or a changed `import go.*`"
            t.dependsOn(stdlibTask, stubs)
        }
        // P-102c: the listing that the native gokt shows next to its own commands, custom tasks of the build script included
        project.tasks.register("goktTasks", GoktTasksTask::class.java) { t ->
            t.group = "gokotlin"
            t.description = "Prints all tasks of this project, with group and description, as one JSON line (what gokt tasks and the gokt palette read); run with -q"
            t.listing.set(project.provider { GoktTasksTask.listing(project) })
            t.outputs.upToDateWhen { false }
        }
        // P-169: one program on the terminal at a time in a build with several gokotlin projects (a service per class loader of this plugin: a build that loads it twice gets two)
        val terminal = project.gradle.sharedServices.registerIfAbsent("gokotlinTerminal-" + System.identityHashCode(GokotlinPlugin::class.java.classLoader), GoktTerminal::class.java) {
            it.maxParallelUsages.set(1)
        }
        project.afterEvaluate {
            if (!ext.runTasks.get()) return@afterEvaluate
            // P-169, P-170: `./gradlew goktRun` skips the libraries, and in a program project the programs of the projects below it
            fun GoktCommandTask.program(name: String) {
                usesService(terminal)
                // P-761: a program may run until it is stopped and holds the project while it does, so the other tasks of the project that the build runs come first
                mustRunAfter(COMMAND_TASKS)
                val selection = ProgramSelection.of(project, name)
                onlyIf("the project is the program that the task name selects") { t -> selection.shouldRun { t.logger.lifecycle(it) } }
            }
            project.tasks.register("goktBuild", GoktBuildTask::class.java) { t ->
                t.wire("build", "Compiles the Kotlin sources to Go below gen/ (gokt build)")
                t.genDir.convention(layout.projectDirectory.dir("gen"))
            }
            project.tasks.register("goktBuildProd", GoktBuildProdTask::class.java) { t ->
                t.wire("build", "The release build (gokt build --prod): gen/ of the closed world (prod.devirtualize of gokt.yaml) plus the PGO profile prod.pgo of gokt.yaml as gen/cmd/<app>/default.pgo")
                t.genDir.convention(layout.projectDirectory.dir("gen"))
                t.profile.convention(layout.file(project.provider { projectConfig.get().prodPgo?.let { rel -> projectDir.resolve(rel).takeIf { it.isFile } } }))
            }
            project.tasks.register("goktRun", GoktRunTask::class.java) { t ->
                t.wire("run", "Builds and runs the program (gokt run); program arguments: --args=\"a b\"")
                t.outputs.upToDateWhen { false } // runs a program: never up to date, never cached
                t.program("goktRun")
            }
            project.tasks.register("goktTest", GoktTestTask::class.java) { t ->
                t.wire("test", "Compiles the Kotlin sources, tests (src/test/kotlin) and fixtures (src/testFixtures/kotlin) to Go and runs go test ./... (gokt test); go test flags: --args=\"-run TestX -v\"")
                t.testSources.from(project.provider { project.fileTree(layout.projectDirectory.dir(projectConfig.get().testSource)) { it.include("**/*.kt") } })
                t.testSources.from(project.provider { project.fileTree(layout.projectDirectory.dir(ProjectConfig.TEST_FIXTURES)) { it.include("**/*.kt") } })
                t.testSources.from(project.provider { pathLibraries.get().map { lib -> project.fileTree(lib.first.resolve(ProjectConfig.TEST_FIXTURES)) { it.include("**/*.kt") } } })
                t.configTest.set(projectConfig.map { it.testSource })
                t.outputs.upToDateWhen { false }
            }
            fun <T> T.api(): T where T : GoktCommandTask, T : UsesApiTool {
                apiBinary.convention(apiTool.flatMap { it.binary })
                dependsOn(apiTool)
                return this
            }
            project.tasks.register("goktApiDump", GoktApiDumpTask::class.java) { t ->
                t.wire("api-dump", "Writes the exported Go surface of the library (built in export mode) to api.txt (gokt api-dump)")
                t.api()
                t.apiFile.convention(ext.apiFile)
            }
            val apiCheck = project.tasks.register("goktApiCheck", GoktApiCheckTask::class.java) { t ->
                t.wire("api-check", "Fails when the exported Go surface lost or changed something of api.txt, with apiStrict also when it grew; prints - and + lines (gokt api-check); part of check when api.txt exists")
                t.api()
                t.apiFile.convention(ext.apiFile)
                t.strict.convention(ext.apiStrict)
                t.marker.convention(layout.buildDirectory.file("gokt/api-check.ok"))
            }
            project.tasks.register("goktExport", GoktExportTask::class.java) { t ->
                t.wire("export", "Writes the library as a self-contained Go module tree to exportDir (gokt export); --no-line")
                t.api()
                t.exportDir.convention(ext.exportDir)
                t.noLine.convention(ext.exportNoLine)
            }
            project.tasks.register("goktExportCheck", GoktExportCheckTask::class.java) { t ->
                t.wire("export", "Fails when exportDir is not what goktExport writes now (gokt export --check)")
                t.api()
                t.exportDir.convention(ext.exportDir)
                t.exported.from(ext.exportDir)
                t.noLine.convention(ext.exportNoLine)
                t.marker.convention(layout.buildDirectory.file("gokt/export-check.ok"))
            }
            sync.configure { it.dependsOn(project.tasks.named("goktBuild")) }
            if (ext.apiFile.get().asFile.isFile) {
                project.tasks.named("check").configure { it.dependsOn(apiCheck) }
                sync.configure { it.dependsOn(apiCheck) }
            }
            project.tasks.register("goktDebug", GoktDebugTask::class.java) { t ->
                t.wire("debug", "Builds with absolute //line paths and starts headless Delve (gokt debug); --break=File.kt:20, --listen=127.0.0.1:2345")
                t.outputs.upToDateWhen { false }
                t.program("goktDebug")
            }
        }
    }
}
