package gokotlin.gradle

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.gradle.testkit.runner.UnexpectedBuildFailure
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

/**
 * Functional tests of the plugin (S8-06): a sample project in a temporary directory, outside the repository tree, that includes a copy of the plugin build
 * (`pluginManagement { includeBuild }`), the installed `gokt` (`./gradlew :cli:installDist`) and the Go toolchain on PATH.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GokotlinPluginTest {
    private val repo = File(System.getProperty("gokt.repoRoot"))
    private val pluginDir = File(System.getProperty("gokt.pluginDir"))
    private val goktHome = repo.resolve("cli/build/install/gokt")
    private val sampleFixture = repo.resolve("tests/plugin/sample")

    /** `<tmp>/repo/{gradle-plugin, gradle/libs.versions.toml, gradle.properties}`: the plugin build with the files it reads from the repository root, without its build output. */
    private lateinit var shared: Path
    private lateinit var pluginCopy: File

    @AfterAll
    fun cleanUp() {
        stopDaemons(serveDir)
        shared.toFile().deleteRecursively()
    }

    @BeforeAll
    fun copyPlugin() {
        shared = java.nio.file.Files.createTempDirectory("gokt-plugin-test")
        pluginCopy = shared.resolve("repo/gradle-plugin").toFile()
        copyTree(pluginDir, pluginCopy, setOf("build", ".gradle", ".kotlin"))
        repo.resolve("gradle").resolve("libs.versions.toml").copyTo(shared.resolve("repo/gradle/libs.versions.toml").toFile().also { it.parentFile.mkdirs() })
        repo.resolve("gradle.properties").copyTo(shared.resolve("repo/gradle.properties").toFile())
        // the plugin build compiles LocalReplaces.kt from the driver module (P-48)
        copyTree(repo.resolve("compiler/driver/src/shared"), shared.resolve("repo/compiler/driver/src/shared").toFile(), emptySet())
    }

    private fun copyTree(from: File, to: File, skip: Set<String>) {
        from.walkTopDown().onEnter { it.name !in skip }.filter { it.isFile }.forEach { f -> f.copyTo(to.resolve(f.relativeTo(from)), overwrite = true) }
    }

    private fun sample(dir: Path): File {
        val out = dir.resolve("sample").toFile()
        copyTree(sampleFixture, out, setOf("build", "gen", ".gradle", "expected.out"))
        fun fill(name: String) = out.resolve(name).let { f ->
            f.writeText(f.readText().replace("@PLUGIN_BUILD@", pluginCopy.path).replace("@GOKT_HOME@", goktHome.path).replace("@BIND_DIR@", repo.resolve("bind").path).replace("@RT@", repo.resolve("rt").path))
        }
        listOf("settings.gradle.kts", "build.gradle.kts", "go.mod").forEach(::fill)
        return out
    }

    private fun toolchainPresent() = assumeTrue(goktHome.resolve("lib").isDirectory, "gokt is not installed: run ./gradlew :cli:installDist at the repository root first")

    /**
     * P-254: the compiler daemons of these builds (`gokt serve`) live in a serve directory of this test run, not in the user's `~/.gokt/serve` (a test must neither use the
     * IDE's daemon nor count it), get a 768 MB heap and end after one idle minute. The Kotlin daemon of the `-PideProbe` builds gets 768 MB (3 GB before P-188; 512 MB passed
     * the probe tests too, the rest is headroom).
     */
    private val serveDir: File get() = shared.resolve("serve").toFile()

    private fun runner(dir: File, vararg args: String, env: Map<String, String> = emptyMap(), serve: File = serveDir) = GradleRunner.create()
        .withProjectDir(dir).withArguments(*args, "--stacktrace", "--max-workers=2", "-Pkotlin.daemon.jvmargs=-Xmx768m", "-Pgokotlin.worker.idleMinutes=1", "-Pgokotlin.worker.maxHeap=768m")
        // the sample needs no download: the standard library and the local rt only
        .withEnvironment(System.getenv() + mapOf("GOPROXY" to "off", "GOFLAGS" to "-mod=mod", "GOKT_SERVE_DIR" to serve.path) + env)

    @Test
    fun `goktRun prints the program output`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val r = runner(project, "goktRun", "-q").build()
        // the gokt log lines go to stderr, ahead of the program output (the bind cache lines only with GOKT_VERBOSE, P-87)
        assertTrue(r.output.endsWith(sampleFixture.resolve("expected.out").readText()), r.output)
        assertTrue(project.resolve("gen/cmd/sample/Main.go").isFile)
        // goktStubs wrote the go.* stubs the IDE reads
        assertTrue(project.resolve("build/gokt/bindings/go/strings.kt").isFile, "stubs missing")
    }

    @Test
    fun `goktRun selected by name runs a program whose only entry is an annotated suspend fun main after a license comment (P-206)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        project.resolve("src/main/kotlin/Main.kt").writeText(
            "/*\n * Copyright 2026 The Authors. Licensed under the Apache License 2.0.\n */\nimport go.strings.toUpper\n\n@Suppress(\"RedundantSuspendModifier\")\nsuspend fun main() {\n    println(toUpper(\"suspended plugin\"))\n}\n",
        )
        val r = runner(project, "goktRun", "--console=plain").build()
        assertEquals(TaskOutcome.SUCCESS, r.task(":goktRun")?.outcome, r.output)
        assertFalse(r.output.contains("skipped: this project is a library"), r.output)
        assertTrue(r.output.contains("SUSPENDED PLUGIN\n"), r.output)
    }

    /** The probe of docs/ide.md: the Kotlin Gradle plugin analyses the sources with the arguments the IDE imports and stops after the frontend (P-265: the metadata compiler of :goktProbe, which :compileKotlin depends on); `e: file:` lines are its errors. No error line: the build succeeds, else it fails. */
    private fun probe(project: File): List<String> = probeResult(runner(project, "-PideProbe", "compileKotlin"))

    private fun probeResult(r: GradleRunner): List<String> {
        val result = r.buildAndFailOrSucceed()
        val errors = result.output.lines().filter { it.startsWith("e: file:") }
        assertEquals(errors.isEmpty(), result.output.contains("BUILD SUCCESSFUL"), result.output)
        return errors
    }

    /** `run()` does not look at the outcome; a failed probe build must still deliver its output. */
    private fun GradleRunner.buildAndFailOrSucceed(): BuildResult = try { build() } catch (e: UnexpectedBuildFailure) { e.buildResult }

    @Test
    fun `the IDE model resolves go imports and the gokotlin stdlib with zero errors, and reports a real error`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        assertEquals(emptyList<String>(), probe(project))
        // the probe is not blind: an error in the user's file is reported at its line
        project.resolve("src/main/kotlin/Main.kt").appendText("val brokenProbe: Int = \"x\"\n")
        val errors = probe(project)
        assertEquals(1, errors.size, errors.toString())
        assertTrue(errors.single().contains("Main.kt:") && errors.single().contains("type mismatch"), errors.single())
        // P-514: `IntrinsicConstEvaluation` is off as in the compiler, a `const val` that gokt refuses is an error here too
        project.resolve("src/main/kotlin/Constants.kt").writeText("const val BIG = 4294967295u + 1u\n")
        val constants = probe(project).filter { "Constants.kt:" in it }
        assertEquals(1, constants.size, constants.toString())
        assertTrue(constants.single().contains("constant value"), constants.single())
    }

    @Test
    fun `compile tasks are disabled without the probe and the sample has no JVM stdlib`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val out = runner(project, "build").build().output
        assertTrue(out.contains(":compileKotlin SKIPPED"), out)
        val deps = runner(project, "dependencies", "--configuration", "compileClasspath").build().output
        assertTrue(!deps.contains("kotlin-stdlib"), deps)
    }

    @Test
    fun `a missing Go toolchain is reported by name with an install hint`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val r = runner(project, "goktStubs", env = mapOf("PATH" to "/nonexistent")).buildAndFail()
        assertTrue(r.output.contains("'go' was not found on PATH") && r.output.contains("Install Go"), r.output)
    }

    @Test
    fun `goktBuild with an rt older than the compiler names both versions and the go get command (P-493)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val module = "github.com/CaspianVahagn/gokotlin/rt"
        project.resolve("go.mod").writeText("module example.com/sample\n\ngo 1.26\n\nrequire $module v0.1.0\n")
        val r = runner(project, "goktBuild").buildAndFail()
        assertTrue(Regex("gokt: go\\.mod requires $module v0\\.1\\.0, older than this compiler \\(gokotlin (v\\S+)\\): run `go get $module@\\1`").containsMatchIn(r.output), r.output)
    }

    @Test
    fun `another Kotlin Gradle plugin version is refused with the pinned version in the message`() {
        val e = assertThrows<org.gradle.api.GradleException> { checkKotlinVersion("2.3.0", "2.5.0", "v0.2.0", ":app") }
        assertTrue(e.message!!.contains("needs the Kotlin Gradle plugin 2.5.0") && e.message!!.contains(":app has 2.3.0"), e.message)
        checkKotlinVersion("2.5.0", "2.5.0", "v0.2.0", ":app")
    }

    // ---- P-48: inputs, outputs and the build cache ----

    private fun outcome(r: BuildResult, task: String = ":goktBuild") = r.task(task)?.outcome

    private fun genFiles(project: File): Map<String, String> =
        project.resolve("gen").walkTopDown().filter { it.isFile }.sortedBy { it.path }.associate { it.relativeTo(project).path to it.readText() }

    /** Runs `goktBuild`, expects [expected], and returns the build. */
    private fun build(project: File, expected: TaskOutcome, what: String, vararg more: String, env: Map<String, String> = emptyMap()): BuildResult {
        val r = runner(project, "goktBuild", *more, env = env).build()
        assertEquals(expected, outcome(r), "$what:\n${r.output}")
        return r
    }

    private fun edit(file: File, change: (String) -> String) = file.writeText(change(file.readText()))

    @Test
    fun `goktBuild is up to date when nothing changed and reruns for a source, go_mod, go_sum, a replaced module or the Go environment (P-48)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        build(project, TaskOutcome.SUCCESS, "first build")
        build(project, TaskOutcome.UP_TO_DATE, "nothing changed")
        // a normal build holds no absolute path: the output of one checkout is right in another (LinePaths.RELATIVE)
        for ((name, text) in genFiles(project)) {
            assertFalse(text.contains(project.path) || text.contains(dir.toString()), "$name holds an absolute path")
            assertTrue(!name.endsWith(".go") || Regex("//line (\\.\\./)+src/main/kotlin/").containsMatchIn(text), "$name: //line paths relative to the Go file (P-298)")
        }

        val main = project.resolve("src/main/kotlin/Main.kt")
        edit(main) { it + "\n// edited\n" }
        build(project, TaskOutcome.SUCCESS, "a .kt edit")
        project.resolve("src/main/kotlin/Extra.kt").writeText("fun extra() = 1\n")
        build(project, TaskOutcome.SUCCESS, "a new .kt file")
        project.resolve("README.md").writeText("not an input\n")
        project.resolve("src/main/kotlin/notes.txt").writeText("not Kotlin\n")
        build(project, TaskOutcome.UP_TO_DATE, "files that are not inputs")

        edit(project.resolve("go.mod")) { it + "\n// edited\n" }
        build(project, TaskOutcome.SUCCESS, "go.mod")
        project.resolve("go.sum").writeText("example.com/x v1.0.0 h1:abc\n")
        build(project, TaskOutcome.SUCCESS, "go.sum")
        build(project, TaskOutcome.UP_TO_DATE, "settled")

        build(project, TaskOutcome.SUCCESS, "GOFLAGS", env = mapOf("GOFLAGS" to "-mod=mod -buildvcs=false"))
        build(project, TaskOutcome.UP_TO_DATE, "GOFLAGS again", env = mapOf("GOFLAGS" to "-mod=mod -buildvcs=false"))
        build(project, TaskOutcome.SUCCESS, "GOTOOLCHAIN", env = mapOf("GOFLAGS" to "-mod=mod -buildvcs=false", "GOTOOLCHAIN" to "local"))
    }

    @Test
    fun `goktBuildProd copies the profile of prod_pgo to gen_cmd, reruns for the profile bytes and goktBuild takes it away again (P-379 phase 2)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val installed = project.resolve("gen/cmd/sample/default.pgo")
        fun prod(expected: TaskOutcome, what: String): BuildResult {
            val r = runner(project, "goktBuildProd").build()
            assertEquals(expected, outcome(r, ":goktBuildProd"), "$what:\n${r.output}")
            return r
        }
        build(project, TaskOutcome.SUCCESS, "a dev build")
        assertFalse(installed.exists(), "a dev build installs no profile")

        // the profile is not read before prod.pgo names it; a name without a file is gokt's error at its place in gokt.yaml
        project.resolve("gokt.yaml").writeText("prod:\n  pgo: profiles/cpu.pgo\n")
        val missing = runner(project, "goktBuildProd").buildAndFail()
        assertTrue(missing.output.contains("gokt.yaml:2: prod.pgo: no profile file 'profiles/cpu.pgo'"), missing.output)

        project.resolve("profiles").mkdirs()
        project.resolve("profiles/cpu.pgo").writeText("profile one")
        prod(TaskOutcome.SUCCESS, "the first prod build")
        assertEquals("profile one", installed.readText())
        prod(TaskOutcome.UP_TO_DATE, "nothing changed")
        project.resolve("profiles/cpu.pgo").writeText("profile two")
        prod(TaskOutcome.SUCCESS, "a changed profile")
        assertEquals("profile two", installed.readText())

        build(project, TaskOutcome.SUCCESS, "a dev build after the prod build")
        assertFalse(installed.exists(), "a dev build takes the profile away again")
        prod(TaskOutcome.SUCCESS, "a prod build after the dev build")
        assertEquals("profile two", installed.readText())
    }

    @Test
    fun `goktBuild reruns when a file below src_main_resources changes, is added or removed, and copies it next to the Go file (P-117)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val resources = project.resolve("src/main/resources")
        resources.mkdirs()
        resources.resolve("greeting.txt").writeText("one\n")
        project.resolve("src/main/kotlin/Main.kt").writeText(
            "import gokotlin.GoEmbed\nimport gokotlin.embedded\n\n@GoEmbed(\"greeting.txt\")\nval greeting: String = embedded()\n\nfun main() {\n    print(greeting)\n}\n",
        )
        build(project, TaskOutcome.SUCCESS, "first build")
        assertEquals("one\n", project.resolve("gen/cmd/sample/greeting.txt").readText())
        build(project, TaskOutcome.UP_TO_DATE, "nothing changed")

        resources.resolve("greeting.txt").writeText("two\n")
        build(project, TaskOutcome.SUCCESS, "an edited resource")
        assertEquals("two\n", project.resolve("gen/cmd/sample/greeting.txt").readText())
        build(project, TaskOutcome.UP_TO_DATE, "settled")

        resources.resolve("unused.txt").writeText("x")
        build(project, TaskOutcome.SUCCESS, "an added resource")
        resources.resolve("unused.txt").delete()
        build(project, TaskOutcome.SUCCESS, "a removed resource")
        build(project, TaskOutcome.UP_TO_DATE, "settled again")
    }

    @Test
    fun `goktBuild reruns when a file of a path dependency changes, and the IDE model gets its sources as a root (P-145)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        // the library lies beside the project, outside its directory: gokt.yaml names it, the task inputs and the source roots follow
        val lib = dir.resolve("greet-lib").toFile()
        lib.resolve("src/main/kotlin/greet").mkdirs()
        lib.resolve("go.mod").writeText("module example.com/greetlib\n\ngo 1.26\n")
        lib.resolve("src/main/kotlin/greet/Greet.kt").writeText("package greet\n\nfun hello(): String = \"one\"\n")
        project.resolve("gokt.yaml").writeText("dependencies:\n  - path: ../greet-lib\n")
        project.resolve("src/main/kotlin/Main.kt").writeText("import greet.hello\n\nfun main() {\n    println(hello())\n}\n")
        build(project, TaskOutcome.SUCCESS, "first build")
        assertTrue(project.resolve("gen/greet/Greet.go").readText().contains("\"one\""), "the library package is generated below gen/")
        build(project, TaskOutcome.UP_TO_DATE, "nothing changed")

        lib.resolve("src/main/kotlin/greet/Greet.kt").writeText("package greet\n\nfun hello(): String = \"two\"\n")
        build(project, TaskOutcome.SUCCESS, "an edit in the library")
        assertTrue(project.resolve("gen/greet/Greet.go").readText().contains("\"two\""))
        build(project, TaskOutcome.UP_TO_DATE, "settled")

        lib.resolve("src/main/kotlin/greet/More.kt").writeText("package greet\n\nfun more() = 1\n")
        build(project, TaskOutcome.SUCCESS, "a new file in the library")
        edit(lib.resolve("go.mod")) { it + "\n// edited\n" }
        build(project, TaskOutcome.SUCCESS, "the library's go.mod")
        assertEquals(lib.resolve("src/main/kotlin").path, project.resolve("build/gokt/dependencies.txt").readText().trim(), "the list that the IDE model reads")
        // P-189: a library outside the build stays a source root of the project, no project dependency
        val model = ideModel(project)
        assertTrue(lib.resolve("src/main/kotlin").canonicalFile in model.roots.getValue(":"), model.toString())
        assertEquals(null, model.projects[":"], model.toString())
    }

    @Test
    fun `goktBuild reruns when a resource of a path dependency changes and copies it next to the library package (P-175)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val lib = dir.resolve("store-lib").toFile()
        lib.resolve("src/main/kotlin/store").mkdirs()
        lib.resolve("src/main/resources/migrations").mkdirs()
        lib.resolve("go.mod").writeText("module example.com/storelib\n\ngo 1.26\n")
        lib.resolve("src/main/kotlin/store/Store.kt").writeText(
            "package store\n\nimport go.embed.FS\nimport gokotlin.GoEmbed\nimport gokotlin.embedded\n\n@GoEmbed(\"migrations\")\nval migrations: FS = embedded()\n\nfun first(): String = migrations.readFile(\"migrations/001.sql\").decodeToString()\n",
        )
        lib.resolve("src/main/resources/migrations/001.sql").writeText("one\n")
        project.resolve("gokt.yaml").writeText("dependencies:\n  - path: ../store-lib\n")
        project.resolve("src/main/kotlin/Main.kt").writeText("import store.first\n\nfun main() {\n    print(first())\n}\n")
        build(project, TaskOutcome.SUCCESS, "first build")
        assertEquals("one\n", project.resolve("gen/store/migrations/001.sql").readText(), "the library's resource is next to its package")
        build(project, TaskOutcome.UP_TO_DATE, "nothing changed")

        lib.resolve("src/main/resources/migrations/001.sql").writeText("two\n")
        build(project, TaskOutcome.SUCCESS, "an edited resource of the library")
        assertEquals("two\n", project.resolve("gen/store/migrations/001.sql").readText())
        build(project, TaskOutcome.UP_TO_DATE, "settled")

        lib.resolve("src/main/resources/migrations/002.sql").writeText("x\n")
        build(project, TaskOutcome.SUCCESS, "an added resource of the library")
        assertEquals("x\n", project.resolve("gen/store/migrations/002.sql").readText())
    }

    @Test
    fun `goktBuild reruns when a replaced local module changes, which go_mod does not show (P-48, Q36)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val rt = dir.resolve("rt-copy").toFile()
        copyTree(repo.resolve("rt"), rt, setOf("build"))
        edit(project.resolve("go.mod")) { it.replace(repo.resolve("rt").path, rt.path) }
        build(project, TaskOutcome.SUCCESS, "first build")
        build(project, TaskOutcome.UP_TO_DATE, "nothing changed")
        rt.resolve("zz_added.go").writeText("package rt\n\nconst Added = 1\n")
        build(project, TaskOutcome.SUCCESS, "a new file in the replaced module")
        val first = rt.walkTopDown().first { it.isFile && it.name == "go.mod" }
        edit(first) { it + "\n// edited\n" }
        build(project, TaskOutcome.SUCCESS, "an edit in the replaced module")
        build(project, TaskOutcome.UP_TO_DATE, "settled")
    }

    @Test
    fun `goktBuild reruns for another toolchain or gokotlin version, not for the same toolchain in another place (P-48)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        build(project, TaskOutcome.SUCCESS, "first build")

        // the same jars, another directory: the classpath is fingerprinted by content
        val home = dir.resolve("gokt-copy").toFile()
        copyTree(goktHome, home, emptySet())
        edit(project.resolve("build.gradle.kts")) { it.replace(goktHome.path, home.path) }
        build(project, TaskOutcome.UP_TO_DATE, "the same toolchain elsewhere")

        // another jar on the toolchain classpath
        java.util.zip.ZipOutputStream(home.resolve("lib/zz-extra.jar").outputStream()).use { z -> z.putNextEntry(java.util.zip.ZipEntry("gokotlin/extra.txt")); z.write("x".toByteArray()); z.closeEntry() }
        build(project, TaskOutcome.SUCCESS, "another toolchain jar")
        build(project, TaskOutcome.UP_TO_DATE, "settled")

        // another gokotlin version: the task runs again (not UP-TO-DATE); since P-260 the native gokt refuses a compiler of another version than its own
        edit(project.resolve("build.gradle.kts")) { it + "\ngokotlin { version = \"v9.9.9\" }\n" }
        val other = runner(project, "goktBuild").buildAndFail()
        assertEquals(TaskOutcome.FAILED, outcome(other, ":goktBuild"), other.output)
        assertTrue(other.output.contains("use gokt v9.9.9"), other.output)
    }

    @Test
    fun `goktStubs is up to date too, and goktRun and goktDebug are never up to date or cacheable (P-48)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val first = runner(project, "goktStubs").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(first, ":goktStubs"), first.output)
        assertEquals(TaskOutcome.UP_TO_DATE, outcome(runner(project, "goktStubs").build(), ":goktStubs"))
        edit(project.resolve("src/main/kotlin/Main.kt")) { it + "\n// edited\n" }
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktStubs").build(), ":goktStubs"))
        assertTrue(project.resolve("build/gokt/bindings/go/strings.kt").isFile)

        for (i in 1..2) {
            val r = runner(project, "goktRun", "-q").build()
            assertEquals(TaskOutcome.SUCCESS, outcome(r, ":goktRun"), r.output)
        }
        assertTrue(GoktBuildTask::class.java.isAnnotationPresent(org.gradle.api.tasks.CacheableTask::class.java))
        assertTrue(GoktStubsTask::class.java.isAnnotationPresent(org.gradle.api.tasks.CacheableTask::class.java))
        for (c in listOf(GoktRunTask::class.java, GoktDebugTask::class.java, GoktBindTask::class.java)) {
            assertFalse(c.isAnnotationPresent(org.gradle.api.tasks.CacheableTask::class.java), "${c.simpleName} must not be cacheable")
            assertTrue(c.isAnnotationPresent(org.gradle.work.DisableCachingByDefault::class.java), c.simpleName)
        }
    }

    @Test
    fun `a new require in go_mod reruns goktStubs and its stubs exist without an import, GOKT_IDE_STUBS=0 takes them away (P-435)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktStubs").build(), ":goktStubs"))
        assertEquals(TaskOutcome.UP_TO_DATE, outcome(runner(project, "goktStubs").build(), ":goktStubs"))
        val dep = dir.resolve("dep").toFile()
        dep.resolve("go.mod").also { it.parentFile.mkdirs() }.writeText("module example.com/dep\n\ngo 1.26\n")
        dep.resolve("dep.go").writeText("package dep\n\nfunc Hello() string { return \"hi\" }\n")
        dep.resolve("sub").mkdirs()
        dep.resolve("sub/sub.go").writeText("package sub\n\nfunc Sub() int { return 1 }\n")
        edit(project.resolve("go.mod")) { it + "\nrequire example.com/dep v0.0.0\n\nreplace example.com/dep => ../dep\n" }
        val again = runner(project, "goktStubs").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(again, ":goktStubs"), "go.mod is an input: ${again.output}")
        assertTrue(project.resolve("build/gokt/bindings/go/example.com/dep.kt").isFile, "the root package of the new requirement, no import")
        assertTrue(project.resolve("build/gokt/bindings/go/example.com/dep/sub.kt").isFile, "its first-level package")
        // the IDE model resolves a file that imports them (the import is written after the stubs exist)
        project.resolve("src/main/kotlin/UsesDep.kt").writeText("import go.example.com.dep.hello\nimport go.example.com.dep.sub.sub\n\nfun usesDep(): String = hello() + sub()\n")
        assertEquals(emptyList<String>(), probe(project))
        project.resolve("src/main/kotlin/UsesDep.kt").delete()
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktStubs", env = mapOf("GOKT_IDE_STUBS" to "0")).build(), ":goktStubs"), "GOKT_IDE_STUBS is an input")
        assertFalse(project.resolve("build/gokt/bindings/go/example.com/dep.kt").exists(), "off for the run")
        assertTrue(project.resolve("build/gokt/bindings/go/strings.kt").isFile)
    }

    @Test
    fun `goktBuild and goktStubs come from the build cache after the outputs are gone, also in another checkout (P-48)`(@TempDir dir: Path) {
        toolchainPresent()
        val cache = dir.resolve("build-cache").toFile()
        fun checkout(name: String): File = sample(dir.resolve(name).also { java.nio.file.Files.createDirectories(it) }).also { p ->
            p.resolve("settings.gradle.kts").appendText("\nbuildCache { local { directory = file(\"${cache.path.replace('\\', '/')}\") } }\n")
        }
        val a = checkout("a")
        val args = arrayOf("goktBuild", "goktStubs", "--build-cache")
        val first = runner(a, *args).build()
        assertEquals(TaskOutcome.SUCCESS, outcome(first, ":goktBuild"), first.output)
        assertEquals(TaskOutcome.SUCCESS, outcome(first, ":goktStubs"), first.output)
        val generated = genFiles(a)
        assertTrue(generated.isNotEmpty())
        val stubs = a.resolve("build/gokt/bindings/go/strings.kt").readText()

        // `clean` of the generated outputs: gen/ and the stubs
        a.resolve("gen").deleteRecursively(); a.resolve("build/gokt/bindings").deleteRecursively()
        val again = runner(a, *args).build()
        assertEquals(TaskOutcome.FROM_CACHE, outcome(again, ":goktBuild"), again.output)
        assertEquals(TaskOutcome.FROM_CACHE, outcome(again, ":goktStubs"), again.output)
        assertEquals(generated, genFiles(a))
        assertEquals(stubs, a.resolve("build/gokt/bindings/go/strings.kt").readText())

        // another checkout of the same project (another directory, nothing built): the same inputs, the same cache entry
        val b = checkout("b")
        val other = runner(b, *args).build()
        assertEquals(TaskOutcome.FROM_CACHE, outcome(other, ":goktBuild"), other.output)
        assertEquals(TaskOutcome.FROM_CACHE, outcome(other, ":goktStubs"), other.output)
        assertEquals(generated, genFiles(b), "a cache hit from another checkout is the same output")

        // a changed source is a miss
        edit(b.resolve("src/main/kotlin/Main.kt")) { it + "\n// edited\n" }
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(b, "goktBuild", "--build-cache").build(), ":goktBuild"))
    }

    // ---- P-03: gokt.yaml is the one home of the project settings; the CLI and the plugin read the same file ----

    /** The sample with a program that needs `bind.extra` (a type two levels away: net/http -> crypto/tls -> crypto/x509) and its sources moved to `kt/`. */
    private fun depthTwoSample(dir: Path): File {
        val project = sample(dir)
        project.resolve("kt").mkdirs()
        project.resolve("src").deleteRecursively()
        project.resolve("kt/Main.kt").writeText("""
            import go.net.http.*

            fun main() {
                val pool = Transport().tlsClientConfig!!.rootCAs!!
                println(pool.equal(pool))
            }
        """.trimIndent() + "\n")
        return project
    }

    /** `gokt build` of the installed distribution, as a user runs it from the shell (no Gradle involved). */
    private fun gokt(project: File, vararg args: String): Pair<Int, String> {
        val p = ProcessBuilder(goktHome.resolve("bin/gokt-jvm").path, *args).directory(project).redirectErrorStream(true).also {
            it.environment().putAll(mapOf("GOKT_BIND_DIR" to repo.resolve("bind").path, "GOPROXY" to "off", "GOFLAGS" to "-mod=mod"))
            it.environment().remove("GOKT_BIND"); it.environment().remove("GOKT_BIND_TRANSITIVE")
        }.start()
        val out = p.inputStream.bufferedReader().readText()
        return p.waitFor() to out
    }

    @Test
    fun `gokt yaml is read by the plugin and by the CLI, and both generate the same gen (P-03)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = depthTwoSample(dir)

        // without the file: the default source directory does not exist, in both
        val noFile = runner(project, "goktBuild").buildAndFail()
        assertTrue(noFile.output.contains("no Kotlin sources"), noFile.output)
        assertEquals(1, gokt(project, "build").first)

        // source only: the type of depth 2 is opaque, in both
        project.resolve("gokt.yaml").writeText("source: kt\n")
        val opaque = runner(project, "goktBuild").buildAndFail()
        assertTrue(opaque.output.contains("equal"), opaque.output)
        val (code, log) = gokt(project, "build")
        assertEquals(1, code, log)
        assertTrue(log.contains("equal"), log)

        project.resolve("gokt.yaml").writeText("source: kt\nbind:\n  extra: [crypto/x509]\n")
        val r = runner(project, "goktBuild").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(r), r.output)
        val byGradle = genFiles(project)
        assertTrue(byGradle.isNotEmpty())
        assertTrue(byGradle.values.any { it.contains(".Equal(") })

        project.resolve("gen").deleteRecursively(); project.resolve("build/gokt").deleteRecursively()
        val (cliCode, cliLog) = gokt(project, "build")
        assertEquals(0, cliCode, cliLog)
        assertEquals(byGradle, genFiles(project), "gokt build and goktBuild generate the same gen/ from the same gokt.yaml")

        // bind.transitive is read too: off, crypto/tls (depth 1) is opaque and the program no longer compiles, in both; gokt.yaml is an input of the task
        project.resolve("gokt.yaml").writeText("source: kt\nbind:\n  extra: [crypto/x509]\n  transitive: false\n")
        val off = runner(project, "goktBuild").buildAndFail()
        assertTrue(off.output.contains("rootCAs"), off.output)
        val (offCode, offLog) = gokt(project, "build")
        assertEquals(1, offCode, offLog)
        assertTrue(offLog.contains("rootCAs"), offLog)
        // an error in the file is reported with its line
        project.resolve("gokt.yaml").writeText("source: kt\nbind:\n  xtra: []\n")
        val bad = runner(project, "goktBuild").buildAndFail()
        assertTrue(bad.output.contains("gokt.yaml:3: unknown key 'bind.xtra'"), bad.output)
    }

    @Test
    fun `a sourceDir in the build script that differs from gokt yaml fails with a message, one that agrees is fine (P-03)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = depthTwoSample(dir)
        project.resolve("gokt.yaml").writeText("source: kt\nbind:\n  extra: [crypto/x509]\n")
        project.resolve("build.gradle.kts").appendText("\ngokotlin { sourceDir = file(\"other\") }\n")
        project.resolve("other").mkdirs()
        val clash = runner(project, "goktBuild").buildAndFail()
        assertTrue(clash.output.contains("`gokotlin { sourceDir }` is 'other', but gokt.yaml says source: kt"), clash.output)

        project.resolve("build.gradle.kts").appendText("\ngokotlin { sourceDir = file(\"kt\") }\n")
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktBuild").build()))
    }

    // ---- P-49, P-254: the warm compiler (the compiler daemon of `gokt serve`) ----

    private val daemonLine = Regex("""compiling in the compiler daemon \(pid (\d+), build (\d+)\)""")

    /** `(pid, build number)` of the compiles that a compiler daemon served in [output] (the native gokt says so with `--info`, which is `GOKT_VERBOSE=1`), in output order. */
    private fun daemonRuns(output: String): List<Pair<Long, Int>> = daemonLine.findAll(output).map { it.groupValues[1].toLong() to it.groupValues[2].toInt() }.toList()
    private fun daemonRuns(r: BuildResult): List<Pair<Long, Int>> = daemonRuns(r.output)

    /** The live compiler daemons of [serve] (the user's own, in `~/.gokt/serve`, are not counted). */
    private fun liveDaemons(serve: File): List<ProcessHandle> = ProcessHandle.allProcesses().filter { p ->
        val cmd = p.info().commandLine().orElse("")
        p.isAlive && cmd.contains("gokotlin.cli.ServeMain") && cmd.contains(serve.path)
    }.toList()

    private fun stopDaemons(serve: File) = liveDaemons(serve).forEach { it.destroyForcibly(); it.onExit().get(30, java.util.concurrent.TimeUnit.SECONDS) }

    @Test
    fun `goktBuild compiles in the compiler daemon that later builds reuse, goktStubs compiles nothing, and gen is the same as without it (P-49, P-252c, P-254)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val first = runner(project, "goktBuild", "goktStubs", "--info").build()
        val a = daemonRuns(first)
        // P-252c: the native gokt writes the stubs itself (gokt bind); only goktBuild hands a compile request to the daemon
        assertEquals(1, a.size, "goktBuild: ${first.output}")
        assertTrue(project.resolve("build/gokt/bindings/go/strings.kt").isFile)
        val generated = genFiles(project)
        assertTrue(generated.isNotEmpty())

        // another Gradle build: the same daemon serves it (the build number goes on)
        edit(project.resolve("src/main/kotlin/Main.kt")) { it + "\n// edited\n" }
        val second = runner(project, "goktBuild", "--info").build()
        val b = daemonRuns(second)
        assertEquals(1, b.size, second.output)
        assertEquals(a.first().first, b.single().first, "the daemon of the first build serves the second")
        assertTrue(b.single().second > a.maxOf { it.second }, "$a then $b")

        // the fallback: one JVM per compile (GOKT_SERVE=off), the same output
        edit(project.resolve("src/main/kotlin/Main.kt")) { it + "\n// edited again\n" }
        val plain = runner(project, "goktBuild", "-Pgokotlin.worker=false", "--info").build()
        assertEquals(emptyList<Pair<Long, Int>>(), daemonRuns(plain), plain.output)
        assertEquals(TaskOutcome.SUCCESS, outcome(plain), plain.output)
        edit(project.resolve("src/main/kotlin/Main.kt")) { it.removeSuffix("\n// edited again\n") }
        val again = runner(project, "goktBuild", "--info").build()
        assertEquals(1, daemonRuns(again).size, again.output)
        // gen/ of the daemon equals gen/ of a one-shot JVM for the same sources
        val viaDaemon = genFiles(project)
        project.resolve("gen").deleteRecursively(); project.resolve("build/gokt").deleteRecursively()
        runner(project, "goktBuild", "-Pgokotlin.worker=false").build()
        assertEquals(viaDaemon, genFiles(project), "the daemon and a one-shot JVM generate the same gen/")
    }

    @Test
    fun `the first build creates the start-up cache in the background, and a later JVM starts from it (P-250)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val home = dir.resolve("gokt-home").toFile()
        val serve = home.resolve("serve")
        val env = mapOf("GOKT_AOT" to "on", "GOKT_HOME" to home.path, "GOKT_VERBOSE" to "1")
        try {
            val first = runner(project, "goktBuild", "--info", env = env, serve = serve).build()
            assertEquals(TaskOutcome.SUCCESS, outcome(first), first.output)
            assertTrue(first.output.contains("gokt: start-up cache missing: ${home.resolve("aot").path}/gokt-") && first.output.contains("(creating it in the background)"), first.output)
            // the daemon runs with its options and names the cache of its toolchain
            val daemon = liveDaemons(serve).single().info().commandLine().orElse("")
            assertTrue(daemon.contains("-Xmx768m") && daemon.contains("-XX:MaxMetaspaceSize=512m") && daemon.contains("-Dgokt.aot.cache=${home.resolve("aot").path}/gokt-"), daemon)
            val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.MINUTES.toNanos(5)
            fun cache() = home.resolve("aot").listFiles { f -> f.name.endsWith(".aot") }?.singleOrNull()
            while (cache() == null && System.nanoTime() < deadline) Thread.sleep(500)
            assertTrue(cache() != null, "no cache after 5 minutes: ${home.resolve("aot").listFiles()?.map { it.name }} ${home.resolve("aot").listFiles { f -> f.name.endsWith(".log") }?.joinToString { it.readText() }}")

            // a JVM of its own for the same toolchain and Java starts from it
            edit(project.resolve("src/main/kotlin/Main.kt")) { it + "\n// edited\n" }
            val second = runner(project, "goktBuild", "-Pgokotlin.worker=false", env = env, serve = serve).build()
            assertEquals(TaskOutcome.SUCCESS, outcome(second), second.output)
            assertTrue(second.output.contains("gokt: start-up cache used: ${cache()!!.path}"), second.output)
        } finally {
            stopDaemons(serve)
        }
    }

    @Test
    fun `two projects with different settings in one build get their own output from one daemon, and the environment of each build reaches it (P-49, Q27)`(@TempDir dir: Path) {
        toolchainPresent()
        val root = sample(dir)
        root.resolve("gokt.yaml").writeText("bind:\n  transitive: false\n")
        // the second project: its sources elsewhere (gokt.yaml), a type two levels away (bind.extra)
        val sub = root.resolve("sub").also { it.mkdirs() }
        root.resolve("go.mod").copyTo(sub.resolve("go.mod"))
        sub.resolve("go.mod").writeText(sub.resolve("go.mod").readText().replace("module example.com/sample", "module example.com/sub"))
        root.resolve("build.gradle.kts").copyTo(sub.resolve("build.gradle.kts"))
        sub.resolve("kt").mkdirs()
        sub.resolve("kt/Main.kt").writeText("""
            import go.net.http.*

            fun main() {
                val pool = Transport().tlsClientConfig!!.rootCAs!!
                println(pool.equal(pool))
            }
        """.trimIndent() + "\n")
        sub.resolve("gokt.yaml").writeText("source: kt\nbind:\n  extra: [crypto/x509]\n")
        root.resolve("settings.gradle.kts").appendText("\ninclude(\"sub\")\n")

        val r = runner(root, "goktBuild", ":sub:goktBuild", "--parallel", "--info").build()
        val runs = daemonRuns(r)
        assertEquals(2, runs.size, r.output)
        assertEquals(1, runs.map { it.first }.distinct().size, "both projects were built by one daemon: $runs")
        assertEquals(runs.minOf { it.second } + 1, runs.maxOf { it.second }, "one after the other, serialized: $runs")
        val rootGen = genFiles(root).filterKeys { !it.startsWith("sub/") }
        assertTrue(rootGen.keys.any { it == "gen/cmd/sample/Main.go" }, rootGen.keys.toString())
        val subGen = sub.resolve("gen").walkTopDown().filter { it.isFile }.associate { it.relativeTo(sub).path to it.readText() }
        assertTrue(subGen.values.any { it.contains(".Equal(") }, subGen.keys.toString())
        assertTrue(rootGen.values.none { it.contains(".Equal(") } && subGen.values.none { it.contains("ToUpper") }, "no output of one project in the other")
        // nothing of sub/ in root: `gen/` of the root holds only the sample
        assertTrue(root.resolve("gen").walkTopDown().filter { it.isFile }.none { it.readText().contains("example.com/sub") })

        // the environment of a build is the one the daemon uses, not the one it started with: GOKT_BIND_TRANSITIVE=0 for this build only (sub needs depth 1)
        sub.resolve("gen").deleteRecursively()
        sub.resolve("build/gokt/last-build").delete()
        val off = runner(root, ":sub:goktBuild", "--info", env = mapOf("GOKT_BIND_TRANSITIVE" to "0")).buildAndFail()
        assertTrue(off.output.contains("rootCAs"), off.output)
        val on = runner(root, ":sub:goktBuild", "--info").build()
        assertEquals(runs.first().first, daemonRuns(on).single().first, "the same daemon, after a build with another environment: ${on.output}")
        assertTrue(sub.resolve("gen/cmd/sub/Main.go").isFile)
    }

    @Test
    fun `the same toolchain in another place is the same daemon, another toolchain another one, and the memory rule starts a fresh one (P-49, P-254)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val serve = dir.resolve("serve").toFile()
        try {
            val a = daemonRuns(runner(project, "goktBuild", "--info", serve = serve).build()).single().first

            // the jars of the same release in another directory (another Gradle cache, ~/.gokt/jars): one daemon for both
            val home = dir.resolve("gokt-copy").toFile()
            copyTree(goktHome, home, emptySet())
            edit(project.resolve("build.gradle.kts")) { it.replace(goktHome.path, home.path) }
            edit(project.resolve("src/main/kotlin/Main.kt")) { it + "\n// edited\n" }
            assertEquals(a, daemonRuns(runner(project, "goktBuild", "--info", serve = serve).build()).single().first, "the toolchain is found at another path: the same daemon")
            java.util.zip.ZipOutputStream(home.resolve("lib/zz-extra.jar").outputStream()).use { z -> z.putNextEntry(java.util.zip.ZipEntry("gokotlin/extra.txt")); z.write("x".toByteArray()); z.closeEntry() }
            edit(project.resolve("src/main/kotlin/Main.kt")) { it + "\n// edited again\n" }
            val c = daemonRuns(runner(project, "goktBuild", "--info", serve = serve).build()).single()
            assertTrue(c.first != a, "another toolchain starts a daemon of its own")
            assertEquals(1, c.second, "its first build")

            // the memory rule: after restartAfter builds the next one is served by a fresh daemon (a running daemon keeps its settings: stop it first)
            stopDaemons(serve)
            edit(project.resolve("src/main/kotlin/Main.kt")) { it + "\n// third\n" }
            val d = daemonRuns(runner(project, "goktBuild", "--info", "-Pgokotlin.worker.restartAfter=2", serve = serve).build()).single()
            edit(project.resolve("src/main/kotlin/Main.kt")) { it + "\n// fourth\n" }
            val e = daemonRuns(runner(project, "goktBuild", "--info", "-Pgokotlin.worker.restartAfter=2", serve = serve).build()).single()
            assertEquals(d.first to 2, e, "the second build is the last one of this daemon")
            edit(project.resolve("src/main/kotlin/Main.kt")) { it + "\n// fifth\n" }
            val f = daemonRuns(runner(project, "goktBuild", "--info", "-Pgokotlin.worker.restartAfter=2", serve = serve).build()).single()
            assertTrue(f.first != d.first && f.second == 1, "a fresh daemon after restartAfter builds: $d $e $f")
        } finally {
            stopDaemons(serve)
        }
    }

    @Test
    fun `two Gradle daemons, a shell and the IDE sync build three projects at once with one compiler JVM, which outlives a Gradle daemon killed with kill -9 (P-254)`(@TempDir dir: Path) {
        toolchainPresent()
        val serve = dir.resolve("serve").toFile()
        // two projects whose Gradle daemons differ (their JVM arguments), so the builds cannot share a Gradle daemon; a third one for the shell
        val projects = listOf("a", "b", "c").map { name ->
            sample(dir.resolve(name)).also { it.resolve("gradle.properties").writeText("org.gradle.jvmargs=-Xmx512m -Dgokt.p254=$name\n") }
        }
        // the shell's gokt: the native gokt of this checkout with the same toolchain (the installed distribution)
        val native = dir.resolve("bin/gokt").toFile()
        val built = ProcessBuilder("go", "build", "-o", native.path, "./gokt").directory(repo).redirectErrorStream(true).start()
        assertEquals(0, built.waitFor(), built.inputStream.readAllBytes().toString(Charsets.UTF_8))
        fun shell(project: File): Pair<Int, String> {
            val pb = ProcessBuilder(native.path, "build").directory(project).redirectErrorStream(true)
            pb.environment().putAll(mapOf("GOKT_SERVE_DIR" to serve.path, "GOKT_JVM_HOME" to goktHome.path, "GOKT_JAVA_HOME" to System.getProperty("java.home"), "GOKT_BIND_DIR" to repo.resolve("bind").path,
                "GOWORK" to "off", "GOFLAGS" to "-mod=mod", "GOPROXY" to "off", "GOKT_VERBOSE" to "1", "GOKT_SERVE_IDLE_MINUTES" to "1", "GOKT_SERVE_HEAP" to "768m"))
            val p = pb.start()
            val text = p.inputStream.readAllBytes().toString(Charsets.UTF_8)
            return p.waitFor() to text
        }
        try {
            // the plugin build is included by both Gradle builds: built once before the builds run at the same time
            projects.take(2).forEach { runner(it, "help", serve = serve).build() }
            // every 50 ms the live compiler daemons of this serve directory; a daemon that lost the race for the lock ends before it loads the compiler (well under a second),
            // so a compiler JVM is one that lives for 2 s or more
            val samples = java.util.concurrent.ConcurrentLinkedQueue<Pair<Long, Set<Long>>>()
            val sampling = java.util.concurrent.atomic.AtomicBoolean(true)
            val sampler = Thread { while (sampling.get()) { samples += System.nanoTime() to liveDaemons(serve).map { it.pid() }.toSet(); Thread.sleep(50) } }.also { it.isDaemon = true; it.start() }
            val pool = java.util.concurrent.Executors.newFixedThreadPool(3)
            val (sync, build, sh) = try {
                // the IDE sync (goktSync) in one Gradle daemon, goktBuild in another, gokt build in a shell
                val s = pool.submit<BuildResult> { runner(projects[0], "goktSync", "--info", serve = serve).build() }
                val b = pool.submit<BuildResult> { runner(projects[1], "goktBuild", "--info", serve = serve).build() }
                val c = pool.submit<Pair<Int, String>> { shell(projects[2]) }
                Triple(s.get(10, java.util.concurrent.TimeUnit.MINUTES), b.get(10, java.util.concurrent.TimeUnit.MINUTES), c.get(10, java.util.concurrent.TimeUnit.MINUTES))
            } finally {
                sampling.set(false); sampler.join()
                pool.shutdownNow()
            }
            assertEquals(TaskOutcome.SUCCESS, outcome(sync), sync.output) // goktSync ran goktStdlib, goktStubs and goktBuild
            assertEquals(TaskOutcome.SUCCESS, outcome(build), build.output)
            assertEquals(0, sh.first, sh.second)
            projects.forEach { assertTrue(it.resolve("gen/cmd/sample/Main.go").isFile, it.path) }
            val pids = (daemonRuns(sync) + daemonRuns(build) + daemonRuns(sh.second)).map { it.first }.toSet()
            assertEquals(1, pids.size, "one compiler daemon compiled for all three: ${sync.output}\n----\n${build.output}\n----\n${sh.second}")
            val lifetime = HashMap<Long, Pair<Long, Long>>()
            for ((t, set) in samples) for (pid in set) lifetime.merge(pid, t to t) { x, y -> minOf(x.first, y.first) to maxOf(x.second, y.second) }
            val long = lifetime.filterValues { (first, last) -> last - first >= 2_000_000_000L }.keys
            assertEquals(pids, long, "one compiler JVM on the machine: ${lifetime.mapValues { (_, v) -> (v.second - v.first) / 1_000_000 }} ms")

            // kill -9 of a Gradle daemon that used it: the compiler daemon is no child of it and keeps serving the other one
            // (Gradle passes the -D of org.gradle.jvmargs to its daemon over its connection, not on the command line: the pid comes from the --info output)
            val gradlePid = Regex("""receive all logging from the daemon \(pid: (\d+)\)""").find(sync.output)?.groupValues?.get(1)?.toLong() ?: error(sync.output)
            val gradle = ProcessHandle.of(gradlePid).orElseThrow()
            assertTrue(gradle.info().commandLine().orElse("").contains("GradleDaemon"), gradle.info().commandLine().orElse(""))
            assertTrue(ProcessHandle.of(pids.single()).flatMap { it.parent() }.map { it.pid() != gradlePid }.orElse(true), "the compiler daemon is no child of the Gradle daemon")
            gradle.destroyForcibly()
            gradle.onExit().get(60, java.util.concurrent.TimeUnit.SECONDS)
            assertTrue(ProcessHandle.of(pids.single()).map { it.isAlive }.orElse(false), "the compiler daemon outlives the Gradle daemon")
            edit(projects[1].resolve("src/main/kotlin/Main.kt")) { it + "\n// edited\n" }
            assertEquals(pids.single(), daemonRuns(runner(projects[1], "goktBuild", "--info", serve = serve).build()).single().first)
        } finally {
            stopDaemons(serve)
        }
    }

    /**
     * P-761: a stand-in `gokt` that writes when it starts and when it ends, one second apart, per project directory and command. Gradle runs the tasks of a project side by
     * side with the configuration cache, so without the service of the project's output the intervals of one directory overlap.
     */
    @Test
    fun `the gokt tasks of one project never run at the same time, the program runs last and other projects run beside them (P-761)`(@TempDir dir: Path) {
        toolchainPresent()
        val top = dir.toFile()
        scaffold(top, "init", "ws", "--workspace", "--local-rt", repo.resolve("rt").path)
        val ws = top.resolve("ws")
        scaffold(ws, "add", "app", "app-a")
        scaffold(ws, "add", "app", "app-b")
        usePluginCopy(ws)
        val log = top.resolve("gokt.log")
        val fake = top.resolve("fake-gokt")
        fake.writeText("#!/bin/sh\nn=\"$(basename \"\$PWD\") $2\"\necho \"begin \$n\" >> ${log.path}\nsleep 1\necho \"end \$n\" >> ${log.path}\n")
        fake.setExecutable(true)
        repeat(2) { i ->
            log.writeText("")
            // a changed source: goktBuild runs again, not up to date and not from the build cache
            listOf("app-a", "app-b").forEach { app -> edit(ws.resolve("$app/src/main/kotlin/Main.kt")) { it + "\n// build $i\n" } }
            val r = runner(ws, "goktRun", "goktTest", "goktBuild", "--parallel", env = mapOf("GOKT_NATIVE" to fake.path)).build()
            val running = HashMap<String, String>()
            val order = HashMap<String, MutableList<String>>()
            var together = false
            for (line in log.readLines()) {
                val (what, project, command) = line.split(' ')
                if (what == "begin") {
                    assertEquals(null, running.put(project, command), "two commands at once in $project:\n${log.readText()}\n${r.output}")
                    order.getOrPut(project) { mutableListOf() }.add(command)
                    together = together || running.size > 1
                } else {
                    running.remove(project)
                }
            }
            if (i == 1) assertTrue(r.output.contains("Reusing configuration cache."), r.output)
            assertEquals(setOf("app-a", "app-b"), order.keys, log.readText())
            for (commands in order.values) assertEquals("run" to listOf("build", "run", "test"), commands.last() to commands.sorted(), log.readText())
            assertTrue(together, "the projects share nothing and run side by side:\n${log.readText()}")
        }
    }

    /** P-761: `goktRun` builds without the tests; in one call with `goktTest` it removed the `_test.go` files before `go test` read them, and the build was green. */
    @Test
    fun `goktRun and goktTest in one call run the tests of every project (P-761)`(@TempDir dir: Path) {
        toolchainPresent()
        val top = dir.toFile()
        scaffold(top, "init", "ws", "--workspace", "--local-rt", repo.resolve("rt").path)
        val ws = top.resolve("ws")
        scaffold(ws, "add", "lib", "core")
        scaffold(ws, "add", "app", "api", "--uses", "core")
        scaffold(ws, "add", "app", "tool")
        usePluginCopy(ws)
        repeat(3) { i ->
            listOf("core", "api", "tool").forEach { ws.resolve("$it/gen").deleteRecursively() }
            val r = runner(ws, "goktRun", "goktTest", "--continue", "--console=plain").build()
            for (ok in listOf("/core/gen/core", "/api/gen/cmd/api", "/tool/gen/cmd/tool")) {
                assertTrue(r.output.lines().any { it.startsWith("ok ") && ok in it }, "run $i: the tests of $ok ran:\n${r.output}")
            }
        }
    }

    /** P-761: two `gokt` beside each other in one project take turns (`build/gokt.lock`); a lock whose process has ended is taken over. */
    @Test
    fun `two gokt commands in one project take turns, and a lock left behind is taken over (P-761)`(@TempDir dir: Path) {
        toolchainPresent()
        val serve = dir.resolve("serve").toFile()
        val project = sample(dir)
        val test = project.resolve("src/test/kotlin/MainTest.kt")
        test.parentFile.mkdirs()
        test.writeText("import kotlin.test.*\n\n@Test\nfun passes() {\n    assertEquals(2, 1 + 1)\n}\n")
        val native = dir.resolve("bin/gokt").toFile()
        val built = ProcessBuilder("go", "build", "-o", native.path, "./gokt").directory(repo).redirectErrorStream(true).start()
        assertEquals(0, built.waitFor(), built.inputStream.readAllBytes().toString(Charsets.UTF_8))
        fun start(vararg args: String): Process {
            val pb = ProcessBuilder(native.path, *args).directory(project).redirectErrorStream(true)
            pb.environment().putAll(mapOf("GOKT_SERVE_DIR" to serve.path, "GOKT_JVM_HOME" to goktHome.path, "GOKT_JAVA_HOME" to System.getProperty("java.home"), "GOKT_BIND_DIR" to repo.resolve("bind").path,
                "GOWORK" to "off", "GOFLAGS" to "-mod=mod", "GOPROXY" to "off", "GOKT_SERVE_IDLE_MINUTES" to "1", "GOKT_SERVE_HEAP" to "768m"))
            return pb.start()
        }
        fun finish(p: Process): Pair<Int, String> {
            val text = p.inputStream.readAllBytes().toString(Charsets.UTF_8)
            return p.waitFor() to text
        }
        val lock = project.resolve("build/gokt.lock")
        try {
            val first = finish(start("test"))
            assertEquals(0, first.first, first.second)
            assertFalse(lock.exists(), "released")

            // held by a process that runs (this one): the command waits and says so
            lock.writeText(ProcessHandle.current().pid().toString())
            val waiting = start("run")
            val line = waiting.inputStream.bufferedReader().readLine()
            assertTrue(line.contains("another gokt command is working in") && line.contains("process ${ProcessHandle.current().pid()}"), line)
            assertFalse(waiting.waitFor(2, java.util.concurrent.TimeUnit.SECONDS), "waits")
            lock.delete()
            val ran = finish(waiting)
            assertEquals(0, ran.first, ran.second)

            // left behind by a process that has ended
            val dead = ProcessBuilder("true").start().also { it.waitFor() }.pid()
            lock.writeText(dead.toString())
            val after = finish(start("build"))
            assertEquals(0, after.first, after.second)
            assertFalse(after.second.contains("another gokt"), after.second)

            // `gokt run` removes the test files that `gokt test` needs: every test run still has them
            val pool = java.util.concurrent.Executors.newSingleThreadExecutor()
            try {
                val runs = pool.submit<List<Pair<Int, String>>> { List(4) { finish(start("run")) } }
                val tests = List(4) { finish(start("test")) }
                for ((code, out) in runs.get(10, java.util.concurrent.TimeUnit.MINUTES)) assertEquals(0, code, out)
                for ((code, out) in tests) {
                    assertEquals(0, code, out)
                    assertTrue(out.lines().any { it.startsWith("ok ") && "/gen/cmd/sample" in it }, out)
                }
            } finally {
                pool.shutdownNow()
            }
        } finally {
            stopDaemons(serve)
        }
    }

    @Test
    fun `goktTest compiles the Kotlin tests and runs go test, a failing test fails the build with its kt line, and the IDE model sees the tests (P-45)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val test = project.resolve("src/test/kotlin/MainTest.kt")
        test.parentFile.mkdirs()
        test.writeText("import kotlin.test.*\n\nclass MainTest {\n    @Test\n    fun passes() {\n        assertEquals(2, 1 + 1)\n    }\n}\n")
        val ok = runner(project, "goktTest", "--args=-v").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(ok, ":goktTest"), ok.output)
        assertTrue(ok.output.contains("--- PASS: TestMainTest_passes"), ok.output)
        assertTrue(project.resolve("gen/cmd/sample/MainTest_test.go").isFile, "the test file is generated next to the program")
        // never up to date: it runs the tests
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktTest").build(), ":goktTest"))
        // goktBuild does not compile the tests
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktBuild").build(), ":goktBuild"))
        assertFalse(project.resolve("gen/cmd/sample/MainTest_test.go").exists(), "a build without tests leaves no _test.go")

        // the IDE model analyses the tests with the sources, and reports an error in one
        assertEquals(emptyList<String>(), probe(project))
        test.appendText("\n@Test\nfun fails() {\n    assertEquals(1, 2, \"in the test\")\n}\n")
        val failed = runner(project, "goktTest").buildAndFail()
        assertTrue(failed.output.contains("MainTest.kt:12: in the test. expected:<1> but was:<2>"), failed.output)
        assertTrue(failed.output.contains("gokt test failed with exit code 1"), failed.output) // P-252c: the native gokt test runs go test
        test.appendText("\nval brokenProbe: Int = \"x\"\n")
        val errors = probe(project)
        assertTrue(errors.size == 1 && errors.single().contains("MainTest.kt:") && errors.single().contains("type mismatch"), errors.toString())
    }

    @Test
    fun `goktStubs binds the go imports of the tests, goktBuild keeps them and the IDE model resolves a test-only Go package (P-173)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        project.resolve("src/main/kotlin/Main.kt").writeText("fun main() {\n    println(\"hello plugin\")\n}\n")
        val test = project.resolve("src/test/kotlin/MainTest.kt")
        test.parentFile.mkdirs()
        test.writeText("import go.strings.toUpper\nimport kotlin.test.*\n\n@Test\nfun upper() {\n    assertEquals(\"HELLO\", toUpper(\"hello\"))\n}\n")
        val stubsFile = project.resolve("build/gokt/bindings/go/strings.kt")
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktStubs").build(), ":goktStubs"))
        assertTrue(stubsFile.isFile, "the test's go.strings is bound")
        assertEquals(emptyList<String>(), probe(project))
        // goktBuild compiles the sources alone and leaves the stubs of the tests; goktStubs stays up to date
        val built = runner(project, "goktBuild", "goktStubs").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(built, ":goktBuild"), built.output)
        assertTrue(stubsFile.isFile, "goktBuild must not take the test's stubs away")
        assertFalse(project.resolve("gen/cmd/sample/Main.go").readText().contains("strings"))
        assertFalse(project.resolve("gen/cmd/sample/MainTest_test.go").exists(), "goktBuild does not compile the tests")
        assertEquals(TaskOutcome.UP_TO_DATE, outcome(built, ":goktStubs"), built.output)
        // a test file is an input of goktStubs: a new test import is bound
        test.writeText("import go.strings.toLower\nimport go.unicode.isUpper\nimport kotlin.test.*\n\n@Test\nfun lower() {\n    assertEquals(\"a\", toLower(\"A\"))\n    assertTrue(isUpper('A'))\n}\n")
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktStubs").build(), ":goktStubs"))
        assertTrue(project.resolve("build/gokt/bindings/go/unicode.kt").isFile)
        assertEquals(emptyList<String>(), probe(project))
        val tested = runner(project, "goktTest").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(tested, ":goktTest"), tested.output)
    }

    @Test
    fun `goktTest compiles the test fixtures with the tests, goktBuild leaves them out, and the IDE model sees them (P-296)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val fixtures = project.resolve("src/testFixtures/kotlin/Fixtures.kt")
        fixtures.parentFile.mkdirs()
        fixtures.writeText("const val GREETING = \"hi\"\n")
        val test = project.resolve("src/test/kotlin/MainTest.kt")
        test.parentFile.mkdirs()
        test.writeText("import kotlin.test.*\n\nclass MainTest {\n    @Test\n    fun usesFixture() {\n        assertEquals(\"hi\", GREETING)\n    }\n}\n")
        val ok = runner(project, "goktTest", "--args=-v").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(ok, ":goktTest"), ok.output)
        assertTrue(ok.output.contains("--- PASS: TestMainTest_usesFixture"), ok.output)
        assertTrue(project.resolve("gen/cmd/sample/Fixtures.go").isFile, "an ordinary Go file next to the program")
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktBuild").build(), ":goktBuild"))
        assertFalse(project.resolve("gen/cmd/sample/Fixtures.go").exists(), "a build without tests leaves no fixture")
        assertEquals(emptyList<String>(), probe(project))
    }

    @Test
    fun `goktTest compiles the test fixtures of a path dependency, the IDE model gets them as a root (P-307)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val lib = dir.resolve("fx-lib").toFile()
        lib.resolve("src/main/kotlin/fx").mkdirs()
        lib.resolve("src/testFixtures/kotlin/fx").mkdirs()
        lib.resolve("go.mod").writeText("module example.com/fxlib\n\ngo 1.26\n")
        lib.resolve("src/main/kotlin/fx/Fx.kt").writeText("package fx\n\nfun one(): Int = 1\n")
        lib.resolve("src/testFixtures/kotlin/fx/Fixtures.kt").writeText("package fx\n\nfun fixtureTwo(): Int = one() + 1\n")
        project.resolve("gokt.yaml").writeText("dependencies:\n  - path: ../fx-lib\n")
        project.resolve("src/main/kotlin/Main.kt").writeText("import fx.one\n\nfun main() {\n    println(one())\n}\n")
        val test = project.resolve("src/test/kotlin/MainTest.kt")
        test.parentFile.mkdirs()
        test.writeText("import fx.fixtureTwo\nimport kotlin.test.*\n\nclass MainTest {\n    @Test\n    fun usesLibraryFixture() {\n        assertEquals(2, fixtureTwo())\n    }\n}\n")
        val ok = runner(project, "goktTest", "--args=-v").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(ok, ":goktTest"), ok.output)
        assertTrue(ok.output.contains("--- PASS: TestMainTest_usesLibraryFixture"), ok.output)
        assertTrue(project.resolve("gen/fx/Fixtures.go").isFile, "an ordinary Go file in the library's package")
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktBuild").build(), ":goktBuild"))
        assertFalse(project.resolve("gen/fx/Fixtures.go").exists(), "a build without tests leaves no fixture")
        val model = ideModel(project)
        assertTrue(lib.resolve("src/testFixtures/kotlin").canonicalFile in model.roots.getValue(":"), model.toString())
    }

    private fun libSample(dir: Path): File {
        val project = sample(dir)
        val lib = project.resolve("src/main/kotlin/lib/Lib.kt")
        lib.parentFile.mkdirs()
        lib.writeText("package lib\n\nfun add(a: Int, b: Int): Int = a + b\n")
        return project
    }

    @Test
    fun `goktApiDump and goktApiCheck write, check and fail on the Go surface, and are up to date when nothing changed (P-82)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = libSample(dir)
        val dumped = runner(project, "goktApiDump").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(dumped, ":goktApiDump"), dumped.output)
        assertEquals(TaskOutcome.SUCCESS, outcome(dumped, ":goktApiTool"), dumped.output)
        val api = project.resolve("api.txt")
        assertTrue(api.readText().contains("lib: func Add(int, int) int"), api.readText())
        assertEquals(TaskOutcome.UP_TO_DATE, outcome(runner(project, "goktApiDump").build(), ":goktApiDump"))

        val ok = runner(project, "goktApiCheck").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(ok, ":goktApiCheck"), ok.output)
        assertEquals(TaskOutcome.UP_TO_DATE, outcome(runner(project, "goktApiCheck").build(), ":goktApiCheck"), "unchanged sources and api.txt")

        // a removed function is a difference: - line; check runs it (api.txt exists, so `check` depends on goktApiCheck)
        edit(project.resolve("src/main/kotlin/lib/Lib.kt")) { it.replace("fun add(a: Int, b: Int): Int = a + b", "fun add(a: Int, b: Int, c: Int): Int = a + b + c") }
        val failed = runner(project, "check").buildAndFail()
        assertEquals(TaskOutcome.FAILED, outcome(failed, ":goktApiCheck"), failed.output)
        assertTrue(failed.output.contains("- lib: func Add(int, int) int"), failed.output)
        assertTrue(failed.output.contains("+ lib: func Add(int, int, int) int"), failed.output)
        // after the dump the check passes again
        runner(project, "goktApiDump").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "check").build(), ":goktApiCheck"))

        // an addition passes, and fails with --strict
        edit(project.resolve("src/main/kotlin/lib/Lib.kt")) { it + "\nfun twice(a: Int): Int = a * 2\n" }
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktApiCheck").build(), ":goktApiCheck"))
        val strict = runner(project, "goktApiCheck", "--strict").buildAndFail()
        assertTrue(strict.output.contains("+ lib: func Twice(int) int"), strict.output)
    }

    @Test
    fun `goktApiCheck is not part of check without api_txt (P-82)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = libSample(dir)
        val r = runner(project, "check", "--dry-run").build()
        assertFalse(r.output.contains(":goktApiCheck"), r.output)
    }

    @Test
    fun `goktSync runs stdlib, stubs and build, adds goktApiCheck only with api_txt, is up to date and reuses the configuration cache (P-101)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = libSample(dir)
        val plan = runner(project, "goktSync", "--dry-run").build().output
        listOf(":goktStdlib", ":goktStubs", ":goktBuild", ":goktSync").forEach { assertTrue(plan.contains(it), "$it in the plan:\n$plan") }
        assertFalse(plan.contains(":goktApiCheck"), plan)

        val first = runner(project, "goktSync", "--configuration-cache").build()
        listOf(":goktStdlib", ":goktStubs", ":goktBuild").forEach { assertEquals(TaskOutcome.SUCCESS, outcome(first, it), "$it:\n${first.output}") }
        assertTrue(project.resolve("build/gokt/bindings").isDirectory && project.resolve("build/gokt/stdlib").isDirectory && project.resolve("gen").isDirectory)
        val second = runner(project, "goktSync", "--configuration-cache").build()
        listOf(":goktStdlib", ":goktStubs", ":goktBuild").forEach { assertEquals(TaskOutcome.UP_TO_DATE, outcome(second, it), "$it:\n${second.output}") }
        assertTrue(second.output.contains("Reusing configuration cache."), second.output)

        // with api.txt the check joins the sync
        runner(project, "goktApiDump").build()
        val withApi = runner(project, "goktSync", "--dry-run").build().output
        assertTrue(withApi.contains(":goktApiCheck"), withApi)
    }

    /** Modification time of every file below `build/gokt/bindings`, `build/gokt/stdlib` and `gen/` of [project], by path: the source roots of the IDE. */
    private fun ideFiles(project: File): Map<String, java.nio.file.attribute.FileTime> =
        listOf("build/gokt/bindings", "build/gokt/stdlib", "gen").flatMap { d -> project.resolve(d).walkTopDown().filter { it.isFile }.toList() }
            .associate { it.relativeTo(project).path to java.nio.file.Files.getLastModifiedTime(it.toPath()) }.toSortedMap()

    /** [before] and [after] are the same times; the message names the files that differ. */
    private fun assertSameTimes(before: Map<String, java.nio.file.attribute.FileTime>, after: Map<String, java.nio.file.attribute.FileTime>, what: String) {
        val differ = (before.keys + after.keys).filter { before[it] != after[it] }.sorted()
        assertEquals(emptyList<String>(), differ, "$what: added, removed or written again")
    }

    @Test
    fun `goktSync writes no file of the IDE source roots whose bytes did not change, also when its tasks run again, and removes the stale ones (P-188)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        // every writer: stubs (go.strings and a test-only go.encoding.hex, P-173), gen/ with two packages, a resource that @GoEmbed copies next to the Go file
        project.resolve("src/main/resources").mkdirs()
        project.resolve("src/main/resources/greeting.txt").writeText("hello\n")
        project.resolve("src/main/kotlin/Main.kt").writeText(
            "import gokotlin.GoEmbed\nimport gokotlin.embedded\nimport go.strings.toUpper\n\n@GoEmbed(\"greeting.txt\")\nval greeting: String = embedded()\n\nfun main() {\n    print(toUpper(greeting))\n    println(extra.twice(2))\n}\n",
        )
        project.resolve("src/main/kotlin/extra/Extra.kt").also { it.parentFile.mkdirs() }.writeText("package extra\n\nfun twice(a: Int): Int = a * 2\n")
        project.resolve("src/test/kotlin/MainTest.kt").also { it.parentFile.mkdirs() }
            .writeText("import go.encoding.hex.encodeToString\nimport kotlin.test.*\n\n@Test\nfun hex() {\n    assertEquals(\"ff\", encodeToString(byteArrayOf(-1)))\n}\n")
        val first = runner(project, "goktSync").build()
        listOf(":goktStdlib", ":goktStubs", ":goktBuild").forEach { assertEquals(TaskOutcome.SUCCESS, outcome(first, it), "$it:\n${first.output}") }
        val before = ideFiles(project)
        listOf("build/gokt/bindings/go/strings.kt", "build/gokt/bindings/go/encoding/hex.kt", "build/gokt/stdlib/kotlin/", "gen/cmd/sample/Main.go", "gen/cmd/sample/greeting.txt", "gen/extra/")
            .forEach { f -> assertTrue(before.keys.any { it.startsWith(f) }, "$f in ${before.keys}") }

        // the same sources: up to date, nothing written
        val second = runner(project, "goktSync").build()
        listOf(":goktStdlib", ":goktStubs", ":goktBuild").forEach { assertEquals(TaskOutcome.UP_TO_DATE, outcome(second, it), "$it:\n${second.output}") }
        assertSameTimes(before, ideFiles(project), "a second goktSync")
        // the tasks run again (a new toolchain or plugin, a Gradle without history): the same bytes, so still nothing written
        val rerun = runner(project, "goktSync", "--rerun-tasks").build()
        listOf(":goktStdlib", ":goktStubs", ":goktBuild").forEach { assertEquals(TaskOutcome.SUCCESS, outcome(rerun, it), "$it:\n${rerun.output}") }
        assertSameTimes(before, ideFiles(project), "goktSync --rerun-tasks")
        // an edit that changes no generated byte (a comment at the end): stubs and gen are generated again, and written nowhere
        edit(project.resolve("src/main/kotlin/Main.kt")) { it + "\n// a comment\n" }
        val edited = runner(project, "goktSync").build()
        listOf(":goktStubs", ":goktBuild").forEach { assertEquals(TaskOutcome.SUCCESS, outcome(edited, it), "$it:\n${edited.output}") }
        assertSameTimes(before, ideFiles(project), "an edit without an effect on the output")

        // stale files still go: a removed package, a removed import, a removed embed; the rest keeps its time
        project.resolve("src/main/kotlin/extra").deleteRecursively()
        project.resolve("src/main/kotlin/Main.kt").writeText("import go.strings.toUpper\n\nfun main() {\n    println(toUpper(\"hello\"))\n}\n")
        project.resolve("src/test/kotlin/MainTest.kt").delete()
        runner(project, "goktSync").build()
        val after = ideFiles(project)
        listOf("build/gokt/bindings/go/encoding/hex.kt", "gen/extra/", "gen/cmd/sample/greeting.txt").forEach { f -> assertTrue(after.keys.none { it.startsWith(f) }, "$f is gone: ${after.keys}") }
        assertFalse(project.resolve("gen/extra").exists(), "the empty package directory is gone too")
        assertEquals(before.filterKeys { it.startsWith("build/gokt/stdlib/") || it == "build/gokt/bindings/go/strings.kt" }, after.filterKeys { it.startsWith("build/gokt/stdlib/") || it == "build/gokt/bindings/go/strings.kt" })
        assertTrue(after.getValue("gen/cmd/sample/Main.go") != before.getValue("gen/cmd/sample/Main.go"), "a changed file is written")
        assertEquals("HELLO\n", runner(project, "goktRun", "-q").build().output.lines().last { it.isNotEmpty() } + "\n")
    }

    @Test
    fun `goktExport twice writes the same bytes, is up to date, and goktExportCheck fails for a stale tree (P-82)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = libSample(dir)
        fun tree(): Map<String, String> = project.resolve("build/gokt/module").walkTopDown().filter { it.isFile }.sortedBy { it.path }.associate { it.relativeTo(project).path to it.readText() }
        val first = runner(project, "goktExport").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(first, ":goktExport"), first.output)
        val a = tree()
        assertTrue(a.keys.any { it.endsWith("lib/Lib.go") } && a.keys.any { it.endsWith("api.txt") }, a.keys.toString())
        assertEquals(TaskOutcome.UP_TO_DATE, outcome(runner(project, "goktExport").build(), ":goktExport"))
        // forced rerun: byte-identical
        val again = runner(project, "goktExport", "--rerun-tasks").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(again, ":goktExport"), again.output)
        assertEquals(a, tree(), "the second export is byte-identical")

        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktExportCheck").build(), ":goktExportCheck"))
        assertEquals(TaskOutcome.UP_TO_DATE, outcome(runner(project, "goktExportCheck").build(), ":goktExportCheck"))
        edit(project.resolve("src/main/kotlin/lib/Lib.kt")) { it + "\nfun twice(a: Int): Int = a * 2\n" }
        val stale = runner(project, "goktExportCheck").buildAndFail()
        assertTrue(stale.output.contains("is not what gokt export writes now"), stale.output)
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktExport").build(), ":goktExport"))
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktExportCheck").build(), ":goktExportCheck"))
    }

    @Test
    fun `goktTasks prints every task as JSON, custom tasks and escapes included, and reuses the configuration cache (P-102c)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        project.resolve("build.gradle.kts").appendText(
            """

            tasks.register("deployDocs") {
                group = "publishing"
                description = "Publishes the docs: a \"quoted\" word and a backslash \\"
                doLast { println("deployed") }
            }
            tasks.register("undocumented")
            """.trimIndent(),
        )
        val first = runner(project, "goktTasks", "-q", "--console=plain", "--configuration-cache").build()
        val line = first.output.lines().first { it.startsWith("[{") }
        val tasks = parseListing(line)
        assertEquals("publishing", tasks["deployDocs"]?.first, line)
        assertEquals("Publishes the docs: a \"quoted\" word and a backslash \\", tasks["deployDocs"]?.second, line)
        assertEquals("other" to "", tasks["undocumented"], line)
        // the plugin's own tasks, with their group and description
        listOf("goktBuild", "goktStubs", "goktSync", "goktTasks", "goktApiCheck").forEach { assertEquals("gokotlin", tasks[it]?.first, "$it in $line") }
        assertTrue(tasks["goktSync"]!!.second.contains("Brings the project up to date"), line)
        assertTrue(tasks.containsKey("build") && tasks.containsKey("tasks"), line)
        // every task names its project (P-172): the root project here
        assertEquals(tasks.size, Regex(""""project":":"[}]""").findAll(line).count(), line)
        // a second run is served from the configuration cache and prints the same
        val second = runner(project, "goktTasks", "-q", "--console=plain", "--configuration-cache").build()
        assertEquals(line, second.output.lines().first { it.startsWith("[{") })
        val verbose = runner(project, "goktTasks", "--configuration-cache").build()
        assertTrue(verbose.output.contains("Reusing configuration cache."), verbose.output)
    }

    /** name -> (group, description) of the one-line JSON listing (flat objects of three string members). */
    private fun parseListing(line: String): Map<String, Pair<String, String>> {
        val str = Regex(""""((?:[^"\\]|\\.)*)"""")
        fun unescape(t: String) = t.replace(Regex("""\\(.)""")) { m -> when (val c = m.groupValues[1]) { "n" -> "\n"; "t" -> "\t"; else -> c } }
        return Regex("""\{[^{}]*\}""").findAll(line).associate { o ->
            val parts = str.findAll(o.value).map { unescape(it.groupValues[1]) }.toList() // name, <name>, group, <group>, description, <description>
            parts[1] to (parts[3] to parts[5])
        }
    }

    /** `gokt <args>` of the installed distribution in [dir] (exit code 0 expected); its settings then include the copy of the plugin build instead of the checkout's. */
    private fun scaffold(dir: File, vararg args: String) {
        val (code, out) = gokt(dir, *args)
        assertEquals(0, code, "gokt ${args.joinToString(" ")}: $out")
    }

    private fun usePluginCopy(root: File) = edit(root.resolve("settings.gradle.kts")) { it.replace("includeBuild(\"${repo.resolve("gradle-plugin").path}\")", "includeBuild(\"${pluginCopy.path}\")") }

    /** The IDE model of a build as a Gradle sync reads it (P-189): per project path, the Kotlin source roots of `main`, the projects and the external modules that `compileClasspath` resolves to. */
    private data class IdeModel(val roots: Map<String, Set<File>>, val projects: Map<String, Set<String>>, val modules: Map<String, Set<String>>) {
        /** Directories that are a Kotlin source root of more than one project: what makes IntelliJ see each of their files twice. */
        fun sharedRoots(): Map<File, List<String>> =
            roots.flatMap { (p, dirs) -> dirs.map { it to p } }.groupBy({ it.first }, { it.second }).filterValues { it.size > 1 }
    }

    private fun ideModel(root: File): IdeModel {
        val script = root.parentFile.resolve("ide-model-${root.name}.init.gradle.kts")
        script.writeText(
            """
            // the build itself, not the included plugin build; a task per project, which may resolve its own configuration
            if (gradle.parent == null) allprojects {
                val path = this.path
                pluginManager.withPlugin("io.github.caspianvahagn.gokotlin") {
                    val kotlin = extensions.getByType(org.gradle.api.tasks.SourceSetContainer::class.java).getByName("main").extensions.getByName("kotlin") as org.gradle.api.file.SourceDirectorySet
                    val classpath = configurations.getByName("compileClasspath").incoming.resolutionResult
                    tasks.register("ideModel") {
                        doLast {
                            kotlin.srcDirs.forEach { println("IDE-ROOT " + path + " " + it.canonicalPath) }
                            classpath.allComponents.forEach { c ->
                                val id = c.id
                                if (id is org.gradle.api.artifacts.component.ProjectComponentIdentifier && id.projectPath != path) println("IDE-PROJECT " + path + " " + id.projectPath)
                                if (id is org.gradle.api.artifacts.component.ModuleComponentIdentifier) println("IDE-MODULE " + path + " " + id.group + ":" + id.module)
                            }
                        }
                    }
                }
            }
            """.trimIndent() + "\n",
        )
        val out = runner(root, "ideModel", "-q", "--no-configuration-cache", "-I", script.path).build().output
        fun lines(tag: String) = out.lines().filter { it.startsWith("$tag ") }.map { it.removePrefix("$tag ").split(" ", limit = 2).let { (p, v) -> p to v } }
            .groupBy({ it.first }, { it.second })
        return IdeModel(
            lines("IDE-ROOT").mapValues { e -> e.value.map(::File).toSet() },
            lines("IDE-PROJECT").mapValues { it.value.toSet() },
            lines("IDE-MODULE").mapValues { it.value.toSet() },
        ).also { assertTrue(it.roots.isNotEmpty(), out) }
    }

    @Test
    fun `a path library that is a project of the build is a module dependency of its consumer, not a second source root, and the probe still sees it (P-189)`(@TempDir dir: Path) {
        toolchainPresent()
        val top = dir.toFile()
        // genki's layout: the root project is the library, app/ depends on it with `path: ..`
        scaffold(top, "init", "shop", "--module", "example.com/shop", "--local-rt", repo.resolve("rt").path)
        val root = top.resolve("shop").canonicalFile
        usePluginCopy(root)
        root.resolve("src/main/kotlin/Main.kt").delete()
        root.resolve("src/main/kotlin/shop/store").mkdirs()
        // P-220: the library uses gokotlin.concurrent (a lock with a block, a group: the hand-written `external class Group`) and imports every other extension of stdlib/ext,
        // so the zero-errors probe below covers the shipped extension sources that `gokt stubs` writes to build/gokt/bindings/gokotlin-ext/, as the IDE analyses them
        val extensions = repo.resolve("stdlib/ext").listFiles { f -> f.isDirectory }.orEmpty().map { it.name }.sorted()
        assertTrue("concurrent" in extensions, extensions.toString())
        root.resolve("src/main/kotlin/shop/store/Store.kt").writeText(
            "package shop.store\n\nimport go.sync.Mutex\n" + extensions.joinToString("") { "import gokotlin.$it.*\n" } +
                "\ndata class User(val name: String)\n\nprivate val mu = Mutex()\n\nfun openStore(path: String): String = mu.withLock { \"store:\" + path }\n\n" +
                "fun warmUp() = group { go { } }\n",
        )
        scaffold(root, "add", "app", "app", "--uses", ".")
        assertTrue(root.resolve("app/gokt.yaml").readText().contains("  - path: ..\n"))
        root.resolve("app/src/main/kotlin/Main.kt").writeText("import shop.store.User\nimport shop.store.openStore\n\nfun main() {\n    println(openStore(User(\"ada\").name))\n}\n")
        val r = runner(root, ":app:goktRun", "-q").build()
        assertTrue(r.output.contains("store:ada\n"), r.output)
        assertEquals(root.resolve("src/main/kotlin").path, root.resolve("app/build/gokt/dependencies.txt").readText().trim(), "the list that the IDE model reads names the library")

        // the IDE model: the library's sources are a root of the library only, the app depends on the library project (an IntelliJ module dependency)
        val model = ideModel(root)
        assertEquals(emptyMap<File, List<String>>(), model.sharedRoots(), model.toString())
        assertTrue(root.resolve("src/main/kotlin") in model.roots.getValue(":"), model.toString())
        assertFalse(root.resolve("src/main/kotlin") in model.roots.getValue(":app"), model.toString())
        assertEquals(setOf(":"), model.projects[":app"], model.toString())
        assertEquals(null, model.projects[":"], model.toString())
        // no JVM stdlib comes in through the library project
        assertFalse(model.modules.values.flatten().any { it.contains("kotlin-stdlib") }, model.toString())
        // the project dependency adds no work to a Gradle build: the JVM tasks stay disabled, the gokotlin tasks are unchanged and reuse the configuration cache
        val assemble = runner(root, ":app:assemble", ":app:goktBuild", "--console=plain").build()
        assertEquals(TaskOutcome.SKIPPED, assemble.task(":app:compileKotlin")?.outcome, assemble.output)
        assertEquals(TaskOutcome.SUCCESS, assemble.task(":app:goktBuild")?.outcome, assemble.output)
        val again = runner(root, ":app:assemble", ":app:goktBuild", "--console=plain").build()
        assertEquals(TaskOutcome.UP_TO_DATE, again.task(":app:goktBuild")?.outcome, again.output)
        assertTrue(again.output.contains("Reusing configuration cache."), again.output)

        // the probe compiles each project on its own: the library's sources are a probe-only root of the app, both analyse with zero errors
        fun probe() = probeResult(runner(root, "-PideProbe", "--continue", ":compileKotlin", ":app:compileKotlin"))
        assertEquals(emptyList<String>(), probe())
        // P-220: the probe saw the extension sources (before P-220: `Concurrent.kt:120:1 Modifier 'external' is not applicable to 'class'.`)
        for (name in extensions) assertTrue(root.resolve("build/gokt/bindings/gokotlin-ext/$name").listFiles().orEmpty().any { it.name.endsWith(".kt") }, "gokotlin-ext/$name is not a stub source of the library")
        // and it is not blind: a wrong use of the library in the app is reported at its line
        root.resolve("app/src/main/kotlin/Main.kt").appendText("val brokenProbe: Int = openStore(\"x\")\n")
        val errors = probe()
        assertEquals(1, errors.size, errors.toString())
        assertTrue(errors.single().contains("app/src/main/kotlin/Main.kt:") && errors.single().contains("type mismatch", ignoreCase = true), errors.single())
    }

    @Test
    fun `a workspace of a library and two apps runs each app, skips the library, tests all and gives every project its IDE model (P-169)`(@TempDir dir: Path) {
        toolchainPresent()
        val top = dir.toFile()
        scaffold(top, "init", "ws", "--workspace", "--local-rt", repo.resolve("rt").path)
        val ws = top.resolve("ws")
        scaffold(ws, "add", "lib", "core")
        scaffold(ws, "add", "app", "app-a", "--uses", "core")
        scaffold(ws, "add", "app", "app-b", "--uses", "core")
        usePluginCopy(ws)
        // the app's scaffolded test imports go.strings, its program does not: `gokt stubs` binds the imports of the tests too (P-173), so the IDE probe below resolves it
        ws.resolve("app-a/src/main/kotlin/Main.kt").writeText("import core.greeting\n\nfun main() {\n    println(greeting(\"app-a\").uppercase())\n}\n")

        val r = runner(ws, ":app-a:goktRun", ":app-b:goktRun", "goktTest").build()
        assertTrue(r.output.contains("HELLO, APP-A\n") && r.output.contains("HELLO, GOKOTLIN\n"), r.output)
        for (task in listOf(":app-a:goktRun", ":app-b:goktRun", ":core:goktTest", ":app-a:goktTest", ":app-b:goktTest")) assertEquals(TaskOutcome.SUCCESS, r.task(task)?.outcome, task)

        // goktRun by name runs the programs one after the other and skips the library; the second run reuses the configuration cache
        repeat(2) { i ->
            val all = runner(ws, "goktRun", "--console=plain").build()
            assertEquals(TaskOutcome.SKIPPED, all.task(":core:goktRun")?.outcome, all.output)
            assertTrue(all.output.contains(":core:goktRun skipped: this project is a library"), all.output)
            assertTrue(all.output.contains("HELLO, APP-A\n") && all.output.contains("HELLO, GOKOTLIN\n"), all.output)
            if (i == 1) assertTrue(all.output.contains("Reusing configuration cache."), all.output)
        }
        // in an app's directory only that app runs
        val one = runner(ws.resolve("app-b"), "goktRun", "-q").build()
        assertFalse(one.output.contains("HELLO, APP-A"), one.output)

        // goktTasks in the root: one line per project (in any order), every task with the path of its project, which the native gokt reads (P-172); in a project only its own line
        val listings = runner(ws, "goktTasks", "-q", "--console=plain").build().output.lines().filter { it.startsWith("[{") }
        assertEquals(listOf(":app-a", ":app-b", ":core"), listings.map { Regex(""""project":"([^"]*)"""").find(it)!!.groupValues[1] }.sorted(), listings.joinToString("\n"))
        listings.forEach { l -> assertEquals(1, Regex(""""project":"([^"]*)"""").findAll(l).map { it.groupValues[1] }.distinct().count(), l) }
        val own = runner(ws.resolve("app-a"), "goktTasks", "-q", "--console=plain").build().output.lines().filter { it.startsWith("[{") }
        assertEquals(1, own.size, own.joinToString("\n"))
        assertTrue(own.single().contains(""""project":":app-a""""), own.single())

        // the IDE model of each project: go imports, the stdlib and the library's sources resolve
        val probe = runner(ws, "-PideProbe", "--continue", ":app-a:compileKotlin", ":app-b:compileKotlin", ":core:compileKotlin").build()
        assertEquals(emptyList<String>(), probe.output.lines().filter { it.startsWith("e: file:") }, probe.output)
        // P-189: in the IDE model the library's sources are a root of :core only, the apps depend on :core
        val model = ideModel(ws)
        assertEquals(emptyMap<File, List<String>>(), model.sharedRoots(), model.toString())
        for (app in listOf(":app-a", ":app-b")) assertEquals(setOf(":core"), model.projects[app], model.toString())
    }

    @Test
    fun `a project added to a single project leaves the root as it was, and both run and test (P-170)`(@TempDir dir: Path) {
        toolchainPresent()
        val top = dir.toFile()
        scaffold(top, "init", "app0", "--module", "example.com/app0", "--local-rt", repo.resolve("rt").path)
        val root = top.resolve("app0")
        usePluginCopy(root)
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(root, "goktBuild").build()))
        val gen = genFiles(root)

        scaffold(root, "add", "lib", "core")
        scaffold(root, "add", "app", "app1", "--uses", "core")
        // in the root, goktRun is the root program's only, and its build has nothing to do: the new projects are no input of the root
        val run = runner(root, "goktRun", "--console=plain").build()
        assertTrue(run.output.contains("gokt: gen/ is up to date"), run.output)
        assertEquals(TaskOutcome.SKIPPED, run.task(":app1:goktRun")?.outcome, run.output)
        assertTrue(run.output.contains(":app1:goktRun skipped: Gradle runs in the gokotlin program"), run.output)
        assertEquals(1, Regex("HELLO, GOKOTLIN\n").findAll(run.output).count(), run.output)
        assertEquals(gen, genFiles(root))

        val app1 = runner(root, ":app1:goktRun", "goktTest").build()
        assertTrue(app1.output.contains("HELLO, GOKOTLIN"), app1.output)
        for (task in listOf(":goktTest", ":core:goktTest", ":app1:goktTest")) assertEquals(TaskOutcome.SUCCESS, app1.task(task)?.outcome, task)

        // the root uses the library too (gokt add dep . core): its IDE model and its program see it
        scaffold(root, "add", "dep", ".", "core")
        root.resolve("src/main/kotlin/Main.kt").writeText("import core.greeting\nimport go.strings.toUpper\n\nfun main() {\n    println(toUpper(greeting(\"app0\")))\n}\n")
        assertTrue(runner(root, "goktRun", "-q").build().output.contains("HELLO, APP0\n"))
        val probe = runner(root, "-PideProbe", "--continue", ":compileKotlin", ":app1:compileKotlin", ":core:compileKotlin").build()
        assertEquals(emptyList<String>(), probe.output.lines().filter { it.startsWith("e: file:") }, probe.output)
        // P-189: the root program is configured before the library below it, and still depends on the :core project instead of owning its sources
        val model = ideModel(root)
        assertEquals(emptyMap<File, List<String>>(), model.sharedRoots(), model.toString())
        assertEquals(setOf(":core"), model.projects[":"], model.toString())
        assertEquals(setOf(":core"), model.projects[":app1"], model.toString())
    }

    @Test
    fun `a root project moved into a directory runs next to the new project, the root has no go_mod (P-174)`(@TempDir dir: Path) {
        toolchainPresent()
        val top = dir.toFile()
        scaffold(top, "init", "app0", "--module", "example.com/app0", "--local-rt", repo.resolve("rt").path)
        val root = top.resolve("app0")
        scaffold(root, "add", "app", "app1", "--move-root", "app0")
        usePluginCopy(root)
        for (f in listOf("go.mod", "gokt.yaml", "src")) assertFalse(root.resolve(f).exists(), "$f left in the root")
        root.resolve("app1/src/main/kotlin/Main.kt").writeText("fun main() {\n    println(\"app1 runs\")\n}\n")

        val r = runner(root, ":app0:goktRun", ":app1:goktRun", "goktTest").build()
        assertTrue(r.output.contains("HELLO, GOKOTLIN\n") && r.output.contains("app1 runs\n"), r.output)
        for (task in listOf(":app0:goktRun", ":app1:goktRun", ":app0:goktTest", ":app1:goktTest")) assertEquals(TaskOutcome.SUCCESS, r.task(task)?.outcome, task)
        // the root project applies no plugin: goktRun by name runs both programs, one at a time
        val all = runner(root, "goktRun", "-q").build()
        assertTrue(all.output.contains("HELLO, GOKOTLIN\n") && all.output.contains("app1 runs\n"), all.output)
    }

    @Test
    fun `a hand-written build with a version catalog gets a library that its root program uses (P-170)`(@TempDir dir: Path) {
        toolchainPresent()
        val root = dir.resolve("shop").toFile().also { it.mkdirs() }
        val settings = "// the shop, written by hand\nrootProject.name = \"shop\"\n\npluginManagement {\n    includeBuild(\"${pluginCopy.path}\")\n    repositories { gradlePluginPortal(); mavenCentral() }\n}\n"
        root.resolve("settings.gradle.kts").writeText(settings)
        root.resolve("gradle").mkdirs()
        root.resolve("gradle/libs.versions.toml").writeText("[plugins]\ngokotlin = { id = \"io.github.caspianvahagn.gokotlin\" }\n")
        val build = "plugins {\n    alias(libs.plugins.gokotlin)\n}\n\nrepositories { mavenCentral() }\n\ngokotlin {\n    goktHome = file(\"${goktHome.path}\")\n    bindDir = file(\"${repo.resolve("bind").path}\")\n}\n\n// a task of the user's own\ntasks.register(\"hello\") { doLast { println(\"hi\") } }\n"
        root.resolve("build.gradle.kts").writeText(build)
        root.resolve("go.mod").writeText("module example.com/shop\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt").path}\n")
        root.resolve("gokt.yaml").writeText("# the shop\nsource: src/main/kotlin # sources\n")
        root.resolve("src/main/kotlin").mkdirs()
        root.resolve("src/main/kotlin/Main.kt").writeText("import core.greeting\n\nfun main() {\n    println(greeting(\"shop\"))\n}\n")

        scaffold(root, "add", "lib", "core")
        scaffold(root, "add", "dep", ".", "core")
        assertEquals(build, root.resolve("build.gradle.kts").readText())
        assertTrue(root.resolve("settings.gradle.kts").readText().startsWith(settings))
        assertEquals("# the shop\nsource: src/main/kotlin # sources\n\ndependencies:\n  - path: ./core\n", root.resolve("gokt.yaml").readText())
        val r = runner(root, "goktRun", ":core:goktTest", "hello", "-q").build()
        assertTrue(r.output.contains("hello, shop\n") && r.output.contains("hi\n"), r.output)
    }
}
