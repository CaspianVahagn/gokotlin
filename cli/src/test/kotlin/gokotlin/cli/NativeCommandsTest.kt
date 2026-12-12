package gokotlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * P-252b: `gokt export`, `gokt api-dump`, `gokt api-check`, `gokt build --debug` and `gokt debug` are orchestrated by the native `gokt` (launcher/src/main/kotlin/NativeExport.kt,
 * NativeApi.kt, NativeDebug.kt); the JVM compiles a request. Until P-252c moves the JVM's other callers to requests, the JVM CLI keeps its own copy of these commands
 * (`Export`, `ApiDump`, `Debugger`). This test holds the two together: the native `gokt` of this checkout (with the toolchain of `:cli:installDist`) and `Cli.execute` give the
 * same exit code, stdout, stderr and files on copies of the same projects (paths of the copies normalised), and the committed interop fixture is what the native export writes.
 */
class NativeCommandsTest {
    companion object {
        private val repo: Path = Path.of(System.getProperty("gokt.repoRoot"))
        private lateinit var gokt: Path

        @BeforeAll
        @JvmStatic
        fun buildLauncher(@TempDir bin: Path) {
            gokt = bin.resolve("gokt")
            val p = ProcessBuilder("go", "build", "-o", gokt.toString(), "./gokt").directory(repo.toFile()).redirectErrorStream(true).start()
            val out = p.inputStream.readAllBytes().toString(Charsets.UTF_8)
            check(p.waitFor() == 0) { "go build ./gokt failed:\n$out" }
        }
    }

    private class Result(val code: Int, val out: String, val err: String) {
        fun normalized(dir: Path): String = "exit $code\n--- stdout\n${out.replace(dir.toString(), "P")}--- stderr\n${err.replace(dir.toString(), "P")}"
    }

    /** The environment of both sides: no variable of the caller that changes a build, no start-up cache. */
    private val env: Map<String, String> =
        System.getenv().filterKeys { it !in setOf("GOKT_TAGS", "GOKT_BIND_TRANSITIVE", "GOKT_VERBOSE", "GOKT_API", "GOKT_BIND") } + mapOf("GOWORK" to "off", "GOKT_AOT" to "off")

    private fun jvm(cwd: Path, vararg args: String): Result {
        val out = ByteArrayOutputStream(); val err = ByteArrayOutputStream()
        val code = Cli.execute(args.toList(), cwd, PrintStream(out, true), PrintStream(err, true), env = env + ("GOKT_BIND_DIR" to repo.resolve("bind").toString()))
        return Result(code, out.toString(), err.toString())
    }

    private fun nativeProcess(cwd: Path, args: List<String>): ProcessBuilder {
        val pb = ProcessBuilder(listOf(gokt.toString(), "--plain") + args).directory(cwd.toFile())
        pb.environment().clear()
        pb.environment().putAll(env)
        pb.environment()["GOKT_JVM_HOME"] = repo.resolve("cli/build/install/gokt").toString()
        pb.environment()["JAVA_HOME"] = System.getProperty("java.home")
        return pb
    }

    private fun native(cwd: Path, vararg args: String): Result {
        val p = nativeProcess(cwd, args.toList()).start()
        val err = CompletableFuture.supplyAsync { p.errorStream.readAllBytes().toString(Charsets.UTF_8) }
        val out = p.inputStream.readAllBytes().toString(Charsets.UTF_8)
        return Result(p.waitFor(), out, err.get())
    }

    private fun write(file: Path, text: String): Path { Files.createDirectories(file.parent); Files.writeString(file, text); return file }

    /** The files below [root] (without `build/`), their text with [root] replaced by `P`. */
    private fun tree(root: Path): Map<String, String> = Files.walk(root).use { s ->
        s.filter { Files.isRegularFile(it) && !root.relativize(it).startsWith("build") }.sorted().toList()
            .associate { root.relativize(it).toString() to Files.readString(it).replace(root.toString(), "P") }
    }

    /** A program (package `app`) over a library (`geo`, `geo.shapes`), with a test. */
    private fun project(dir: Path): Path {
        write(dir.resolve("go.mod"), "module example.com/geo\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        write(dir.resolve("src/main/kotlin/app/Main.kt"), "package app\n\nimport geo.area\nimport geo.shapes.Circle\n\nfun main() {\n    val c = Circle(2.0)\n    println(\"area=\" + area(c))\n}\n")
        write(dir.resolve("src/main/kotlin/geo/Geo.kt"), "package geo\n\nimport geo.shapes.Shape\n\nfun area(s: Shape): Double = s.area()\n")
        write(dir.resolve("src/main/kotlin/geo/shapes/Shapes.kt"), "package geo.shapes\n\ninterface Shape {\n    fun area(): Double\n}\n\nclass Circle(val r: Double) : Shape {\n    override fun area(): Double = 3.0 * r * r\n}\n")
        write(dir.resolve("src/test/kotlin/geo/GeoTest.kt"), "package geo\n\nimport kotlin.test.Test\nimport kotlin.test.assertEquals\n\nclass GeoTest {\n    @Test\n    fun one() { assertEquals(1, 1) }\n}\n")
        return dir
    }

    /** Runs [args] on both copies (after [prepare] on each) and asserts the same result and files; returns the native result. */
    private fun same(tmp: Path, name: String, prepare: (Path) -> Unit, vararg args: String): Result {
        val a = tmp.resolve("$name-jvm"); val b = tmp.resolve("$name-native")
        prepare(a); prepare(b)
        val viaJvm = jvm(a, *args)
        val viaNative = native(b, *args)
        assertEquals(viaJvm.normalized(a), viaNative.normalized(b), "gokt ${args.joinToString(" ")}")
        assertEquals(tree(a), tree(b), "the files after gokt ${args.joinToString(" ")}")
        return viaNative
    }

    @Test
    fun `the committed interop fixture is what the native export writes`() {
        val lib = repo.resolve("tests/interop/consumer_lib")
        val r = native(lib, "export", "--out", "../consumer/lib", "--check")
        assertEquals(0, r.code, r.err)
        assertEquals("gokt: ../consumer/lib is up to date\n", r.out)
        assertTrue(Files.readString(lib.resolve("build/gokt/request.json")).contains("\"targets\": {\"export\": "), "the export went through a compile request")
    }

    @Test
    fun `export, its check, the line modes and the refusals are the same on both sides`(@TempDir tmpDir: Path) {
        val tmp = tmpDir.toRealPath()
        val exported = same(tmp, "export", { project(it) }, "export", "--out", "out")
        assertEquals("gokt: exported 2 packages (2 Go files) to out\n", exported.out)
        same(tmp, "noline", { project(it) }, "export", "--out", "out", "--no-line")
        same(tmp, "nout", { project(it) }, "export")
        same(tmp, "stage", { project(it) }, "export", "--out", "build/gokt/export/x")
        // a stale tree: a changed package, a package that is gone, a README and a licence of the repository, a .git
        val stale = { d: Path ->
            project(d)
            write(d.resolve("out/go.mod"), "// Code generated by gokotlin. DO NOT EDIT.\nmodule example.com/geo\n")
            write(d.resolve("out/old/deep/Old.go"), "// Code generated by gokotlin. DO NOT EDIT.\npackage deep\n")
            write(d.resolve("out/README.md"), "# my repository\n")
            write(d.resolve("out/LICENSE"), "MIT\n")
            write(d.resolve("out/.git/config"), "[core]\n")
            Unit
        }
        assertEquals(1, same(tmp, "stalecheck", stale, "export", "--out", "out", "--check").code)
        assertEquals(0, same(tmp, "staleupdate", stale, "export", "--out", "out").code)
        assertEquals(1, same(tmp, "foreign", { d -> project(d); write(d.resolve("out/go.mod"), "module x\n") }, "export", "--out", "out").code)
        assertEquals(1, same(tmp, "library-program-only", { d -> project(d); Files.delete(d.resolve("src/main/kotlin/geo/Geo.kt")); Files.delete(d.resolve("src/main/kotlin/geo/shapes/Shapes.kt")); write(d.resolve("src/main/kotlin/app/Main.kt"), "package app\n\nfun main() {}\n") }, "export", "--out", "out").code)
    }

    @Test
    fun `api-dump and api-check are the same on both sides, with and without a build`(@TempDir tmpDir: Path) {
        val tmp = tmpDir.toRealPath()
        same(tmp, "dump", { project(it) }, "api-dump")
        val grown = { d: Path ->
            project(d)
            assertEquals(0, jvm(d, "api-dump").code)
            write(d.resolve("src/main/kotlin/geo/Geo.kt"), "package geo\n\nimport geo.shapes.Shape\n\nfun area(s: Shape): Double = s.area()\n\nfun perimeter(): Int = 4\n")
            Unit
        }
        assertEquals(0, same(tmp, "check", grown, "api-check").code)
        assertEquals(1, same(tmp, "strict", grown, "api-check", "--strict").code)
        val tree = { d: Path ->
            project(d)
            assertEquals(0, jvm(d, "export", "--out", "out").code)
            Unit
        }
        same(tmp, "dir", tree, "api-dump", "--dir", "out", "--out", "out/api2.txt")
        assertEquals(0, same(tmp, "dircheck", tree, "api-check", "--dir", "out", "--api", "out/api.txt", "--strict").code)
        assertEquals(1, same(tmp, "dirmissing", tree, "api-check", "--dir", "nope").code)
    }

    @Test
    fun `build --debug writes absolute line paths and the debug binary on both sides`(@TempDir tmpDir: Path) {
        val tmp = tmpDir.toRealPath()
        val r = same(tmp, "debug", { project(it) }, "build", "--debug")
        assertEquals("${tmp.resolve("debug-native/build/gokt/debug/app")}\n", r.out)
        assertTrue(Files.isExecutable(tmp.resolve("debug-native/build/gokt/debug/app")))
        assertTrue(Files.readString(tmp.resolve("debug-native/gen/cmd/app/Main.go")).contains("//line ${tmp.resolve("debug-native/src/main/kotlin/app/Main.kt")}:"))
        same(tmp, "debuglib", { d -> project(d); Files.delete(d.resolve("src/main/kotlin/app/Main.kt")) }, "build", "--debug")
        assertEquals(1, same(tmp, "nothing", { d -> project(d); Files.delete(d.resolve("src/main/kotlin/app/Main.kt")) }, "debug").code)
        assertEquals(1, same(tmp, "nobreak", { project(it) }, "debug", "--break", "Nope.kt:3").code)
    }

    @Test
    fun `gokt debug starts Delve, sets the breakpoints and stops at the Kotlin line`(@TempDir tmpDir: Path) {
        assumeTrue(Debugger.findDlv() != null, "dlv is not installed: SKIP")
        val dir = project(tmpDir.toRealPath().resolve("p"))
        val p = nativeProcess(dir, listOf("debug", "--listen", "127.0.0.1:0", "--break", "Main.kt:8", "--", "x")).start()
        val err = CompletableFuture.supplyAsync { p.errorStream.readAllBytes().toString(Charsets.UTF_8) }
        try {
            val stdout = BufferedReader(InputStreamReader(p.inputStream, Charsets.UTF_8))
            val first = stdout.readLine()
            assertNotNull(first, "no output of Delve: ${if (p.waitFor(1, TimeUnit.MINUTES)) err.get() else "running"}")
            val address = Regex("""API server listening at: (\S+)""").find(first!!)?.groupValues?.get(1)
            assertNotNull(address, first)
            CompletableFuture.runAsync { stdout.lineSequence().forEach { } }
            DelveClient.connect(address!!).use { c ->
                val stop = c.call("RPCServer.Command", """{"name":"continue"}""")
                assertTrue(stop.ok, stop.raw)
                assertEquals(dir.resolve("src/main/kotlin/app/Main.kt").toString() to 8, stop.stopLocation(), stop.raw)
                c.call("RPCServer.Detach", """{"Kill":true}""")
            }
            assertTrue(p.waitFor(1, TimeUnit.MINUTES), "gokt debug did not end with Delve")
            assertEquals(0, p.exitValue(), err.get())
            assertTrue(err.get().contains("gokt: Delve listens on $address (program stopped at its entry; breakpoints: Main.kt:8)\n  terminal : dlv connect $address   then: continue\n"), err.get())
        } finally {
            p.destroyForcibly()
        }
    }
}
