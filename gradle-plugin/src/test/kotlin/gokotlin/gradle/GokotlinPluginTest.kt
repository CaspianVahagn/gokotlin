package gokotlin.gradle

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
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
    fun cleanUp() { shared.toFile().deleteRecursively() }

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

    private fun runner(dir: File, vararg args: String, env: Map<String, String> = emptyMap()) = GradleRunner.create()
        .withProjectDir(dir).withArguments(*args, "--stacktrace", "--max-workers=2", "-Pkotlin.daemon.jvmargs=-Xmx3g")
        .withEnvironment(System.getenv() + mapOf("GOPROXY" to "off", "GOFLAGS" to "-mod=mod") + env) // the sample needs no download: the standard library and the local rt only

    @Test
    fun `goktRun prints the program output`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val r = runner(project, "goktRun", "-q").build()
        // the gokt log lines (bind cache ...) go to stderr, ahead of the program output
        assertTrue(r.output.endsWith(sampleFixture.resolve("expected.out").readText()), r.output)
        assertTrue(project.resolve("gen/cmd/sample/Main.go").isFile)
        // goktStubs wrote the go.* stubs the IDE reads
        assertTrue(project.resolve("build/gokt/bindings/go/strings.kt").isFile, "stubs missing")
    }

    /** The probe of docs/ide.md: the Kotlin Gradle plugin analyses the sources with the arguments the IDE imports; `e: file:` lines are frontend errors (the JVM backend then gives up, expected). */
    private fun probe(project: File): List<String> =
        runner(project, "-PideProbe", "compileKotlin").buildAndFail().output.lines().filter { it.startsWith("e: file:") }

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
    fun `another Kotlin Gradle plugin version is refused with the pinned version in the message`() {
        val e = assertThrows<org.gradle.api.GradleException> { checkKotlinVersion("2.3.0", "2.4.21", "v0.2.0", ":app") }
        assertTrue(e.message!!.contains("needs the Kotlin Gradle plugin 2.4.21") && e.message!!.contains(":app has 2.3.0"), e.message)
        checkKotlinVersion("2.4.21", "2.4.21", "v0.2.0", ":app")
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
            assertTrue(!name.endsWith(".go") || text.contains("//line src/main/kotlin/"), "$name: relative //line paths")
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

        edit(project.resolve("build.gradle.kts")) { it + "\ngokotlin { version = \"v9.9.9\" }\n" }
        build(project, TaskOutcome.SUCCESS, "the gokotlin version")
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
}
