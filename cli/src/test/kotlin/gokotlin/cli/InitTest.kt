package gokotlin.cli

import gokotlin.driver.ProjectConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path

/** `gokt init` (S8-07) of `gokt-jvm`, which runs the native gokt since P-252d (the test task sets GOKT_NATIVE to the checkout's, built by `:nativeGokt`): the scaffold builds and runs. */
class InitTest {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))

    private class Captured { val bytes = ByteArrayOutputStream(); val stream = PrintStream(bytes, true); override fun toString() = bytes.toString() }

    private fun init(dir: Path, vararg args: String, log: Captured = Captured()): Int = Cli.execute(listOf("init") + args + dir.toString(), dir.parent, log.stream, log.stream)

    private fun snapshot(dir: Path) = Files.walk(dir).use { s ->
        s.filter { Files.isRegularFile(it) }.sorted().map { dir.relativize(it).toString() to Files.readAllBytes(it).toList() }.toList()
    }

    @Test
    fun `init writes the scaffold, refuses a non-empty directory without --force, and is byte-identical for the same arguments`(@TempDir tmp: Path) {
        val a = tmp.resolve("a"); val b = tmp.resolve("b")
        val args = arrayOf("--module", "example.com/hello", "--name", "hello", "--local-rt", repo.resolve("rt").toString())
        val log = Captured()
        assertEquals(0, init(a, *args, log = log), log.toString())
        for (f in listOf("go.mod", "settings.gradle.kts", "build.gradle.kts", "src/main/kotlin/Main.kt", "gokt.yaml", ".gitignore", "README.md", ".run/goktRun.run.xml", ".run/goktDebug.run.xml",
            "gradle/wrapper/gradle-wrapper.jar", "gradle/wrapper/gradle-wrapper.properties", "gradlew", "gradlew.bat")) assertTrue(Files.isRegularFile(a.resolve(f)), "missing $f")
        assertTrue(Files.isExecutable(a.resolve("gradlew")))
        // P-250: the scaffold's Gradle daemon has room for the Kotlin Gradle plugin (the default 384 MB metaspace is not enough) and writes no heap dump into the project
        assertTrue(Files.readAllLines(a.resolve("gradle.properties")).contains("org.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=1g -XX:-HeapDumpOnOutOfMemoryError"))
        assertTrue(log.toString().contains("LOCAL SETUP") && log.toString().contains("installDist"), "the local dependency is said out loud: $log")
        val goMod = Files.readString(a.resolve("go.mod"))
        assertEquals("module example.com/hello\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n", goMod)
        val config = ProjectConfig.parse(Files.readString(a.resolve("gokt.yaml")))
        assertEquals("src/main/kotlin", config.source); assertEquals(true, config.bindTransitive); assertEquals(emptyList<String>(), config.bindExtra)
        // P-168 (GK-037): `program:` and `dependencies:` are in the template, commented out with an example (the file still parses with the defaults)
        val yaml = Files.readString(a.resolve("gokt.yaml"))
        assertTrue(yaml.contains("# program: genki") && yaml.contains("# dependencies:") && yaml.contains("#   - path: ../lib"), yaml)
        assertEquals(null, config.program); assertEquals(emptyList<ProjectConfig.Dependency>(), config.dependencies)
        assertTrue(Files.readString(a.resolve(".gitignore")).lines().containsAll(listOf("gen/", "build/", ".gradle/")))

        // a second run in the same directory fails and changes nothing; --force overwrites
        val before = snapshot(a)
        val again = Captured()
        assertEquals(1, init(a, *args, log = again))
        assertTrue(again.toString().contains("is not empty") && again.toString().contains("--force"), again.toString())
        assertEquals(before, snapshot(a))
        Files.writeString(a.resolve("go.mod"), "edited\n")
        assertEquals(0, init(a, *args, "--force"))
        assertEquals(before, snapshot(a))

        // same arguments, other directory: byte-identical files
        assertEquals(0, init(b, *args))
        assertEquals(snapshot(a), snapshot(b))
    }

    @Test
    fun `without --module the module path comes from the directory name and the output says so`(@TempDir tmp: Path) {
        val dir = Files.createDirectories(tmp.resolve("My App"))
        val log = Captured()
        assertEquals(0, init(dir, log = log), log.toString())
        assertTrue(log.toString().contains("no --module given: using example.com/my-app"), log.toString())
        assertTrue(Files.readString(dir.resolve("go.mod")).startsWith("module example.com/my-app\n"))
    }

    @Test
    fun `the published setup names JitPack, the plugin module fallback and the gokt version`(@TempDir tmp: Path) {
        val dir = tmp.resolve("p")
        assertEquals(0, init(dir, "--module", "example.com/p", "--gokt-version", "0.9.1", "--maven-local"))
        val settings = Files.readString(dir.resolve("settings.gradle.kts"))
        assertTrue(settings.contains("mavenLocal()") && settings.contains("maven(\"https://jitpack.io\")"), settings)
        assertTrue(settings.contains("useModule(\"com.github.CaspianVahagn.gokotlin:gradle-plugin:\${requested.version}\")"), settings)
        assertTrue(Files.readString(dir.resolve("build.gradle.kts")).contains("version \"v0.9.1\""))
        assertEquals("module example.com/p\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.9.1\n", Files.readString(dir.resolve("go.mod")))
        assertEquals(0, init(tmp.resolve("q"), "--module", "example.com/q"))
        assertTrue(!Files.readString(tmp.resolve("q/settings.gradle.kts")).contains("mavenLocal"))
    }

    @Test
    fun `a bad command line is reported`(@TempDir tmp: Path) {
        val log = Captured()
        assertEquals(2, init(tmp.resolve("x"), "--bogus", log = log))
        assertTrue(log.toString().contains("unknown option '--bogus'"), log.toString())
        val rt = Captured()
        assertEquals(2, init(tmp.resolve("y"), "--local-rt", tmp.toString(), log = rt))
        assertTrue(rt.toString().contains("--local-rt must be the rt/ directory"), rt.toString())
    }

    /** The scaffold of the acceptance criterion: `gokt init <dir> --local-rt <repo>/rt && ./gradlew goktRun` prints the hello output. Needs `go`, the installed gokt (the cli test task depends on installDist) and the cached Gradle distribution. */
    @Test
    fun `the scaffold builds and runs with its own Gradle wrapper`(@TempDir tmp: Path) {
        val dir = tmp.resolve("hello")
        assertEquals(0, init(dir, "--module", "example.com/hello", "--local-rt", repo.resolve("rt").toString()))
        val pb = ProcessBuilder("./gradlew", "goktRun", "-q", "--console=plain", "--max-workers=2").directory(dir.toFile()).redirectErrorStream(true)
        pb.environment()["JAVA_HOME"] = System.getProperty("java.home")
        pb.environment()["GOPROXY"] = "off"
        pb.environment().remove("GOFLAGS")
        // P-254: the task compiles in a compiler daemon; this test's own, below tmp, not the user's in ~/.gokt/serve, and stopped at the end
        val serve = tmp.resolve("serve")
        pb.environment()["GOKT_SERVE_DIR"] = serve.toString()
        val out = try {
            val p = pb.start()
            val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
            assertTrue(p.waitFor(10, java.util.concurrent.TimeUnit.MINUTES), "gradlew timed out")
            assertEquals(0, p.exitValue(), out)
            out
        } finally {
            ProcessHandle.allProcesses().filter { it.info().commandLine().orElse("").contains("gokotlin.cli.ServeMain $serve") }.forEach { it.destroyForcibly() }
        }
        assertTrue(out.endsWith("HELLO, GOKOTLIN\n"), out)
        assertTrue(Files.isRegularFile(dir.resolve("gen/cmd/hello/Main.go")))
    }
}
