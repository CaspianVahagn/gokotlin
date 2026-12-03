package gokotlin.gradle

import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Assertions.assertEquals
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
}
