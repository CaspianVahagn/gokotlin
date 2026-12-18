package gokotlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-252a: the JVM end of a compile request of the native `gokt` ([CompileMain], [CompileRequest]): it reads nothing but the request and the files it lists, compiles what
 * `gokt build` compiles, answers with the program and the package targets, and refuses a request of another format in one line. P-260: and a request without stubs.
 */
class CompileMainTest {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))
    private val env: Map<String, String> = System.getenv() + ("GOKT_BIND_DIR" to repo.resolve("bind").toString())

    private class Captured { val bytes = ByteArrayOutputStream(); val stream = PrintStream(bytes, true); override fun toString() = bytes.toString() }

    private fun write(file: Path, text: String): Path { Files.createDirectories(file.parent); Files.writeString(file, text); return file }

    private fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    private fun list(paths: List<Path>) = paths.joinToString(", ", "[", "]") { q(it.toString()) }

    /** A program in two packages with a test, and a gokt.yaml that the request contradicts (the JVM must not read it). */
    private fun project(dir: Path): Path {
        write(dir.resolve("go.mod"), "module example.com/req\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        write(dir.resolve("src/main/kotlin/app/Main.kt"), "package app\n\nimport app.util.twice\nimport go.strings.toUpper\n\nfun main() {\n    println(toUpper(\"n=\") + twice(21))\n}\n")
        write(dir.resolve("src/main/kotlin/app/util/Util.kt"), "package app.util\n\nfun twice(n: Int): Int = n * 2\n")
        write(dir.resolve("src/test/kotlin/app/util/UtilTest.kt"), "package app.util\n\nimport kotlin.test.Test\nimport kotlin.test.assertEquals\n\nclass UtilTest {\n    @Test\n    fun twice() { assertEquals(4, twice(2)) }\n}\n")
        return dir
    }

    private fun sources(dir: Path, sub: String): List<Path> =
        if (!Files.isDirectory(dir.resolve(sub))) emptyList() else Files.walk(dir.resolve(sub)).use { s -> s.filter { it.toString().endsWith(".kt") }.sorted().toList() }

    private val stubCache = HashMap<Path, List<Path>>()

    /** The stubs of the project in [dir] as the native `gokt` writes them (`gokt bind`: the Go packages' stubs, the extension sources), sorted. */
    private fun stubsOf(dir: Path): List<Path> = stubCache.getOrPut(dir) {
        val log = Captured()
        val bindings = TestBuild.stubs(dir, log.stream, env = env) ?: error("gokt bind failed in $dir: $log")
        Files.walk(bindings).use { s -> s.filter { it.toString().endsWith(".kt") }.sorted().toList() }
    }

    /**
     * The request as the launcher writes it (launcher/src/main/kotlin/CompileRequest.kt), with the [stubs] it names (default: the native `gokt`'s of the project, [stubsOf]);
     * [noStubs] leaves the member out, as a `gokt` of another version or the hidden `build-request` does.
     */
    private fun request(
        dir: Path, program: String?, tests: Boolean, format: Int = CompileRequest.FORMAT, targets: String = "\"gen\"", linePaths: String = "relative", exportCheck: Boolean = false,
        stubs: List<Path>? = null, noStubs: Boolean = false,
    ): Path {
        val named = if (noStubs) null else stubs ?: stubsOf(dir)
        val main = sources(dir, "src/main/kotlin")
        val testFiles = sources(dir, "src/test/kotlin")
        val text = """
            {
              "format": $format,
              "gokt": "v9.9.9-test",
              "command": "compile",
              "root": ${q(dir.toString())},
              "module": "example.com/req",
              "work": ${q(dir.resolve("build/gokt").toString())},
              "gen": ${q(dir.resolve("gen").toString())},
              "program": ${program?.let { q(it) } ?: "null"},
              "targets": $targets,
              "sources": ${list(main)},
              "tests": ${list(if (tests) testFiles else emptyList())},
              "uncompiledTests": ${list(if (tests) emptyList() else testFiles)},
              "resources": ${q(dir.resolve("src/main/resources").toString())},
              "libraries": [],
              "bind": {"transitive": true, "extra": [], "nonNull": [], "tags": [], "cache": ${q(dir.resolve("build/gokt/cache").toString())}},
              ${if (named == null) "" else "\"stubs\": ${list(named)},"}
              "linePaths": "$linePaths",
              "exportCheck": $exportCheck,
              "response": ${q(dir.resolve("build/gokt/response.json").toString())}
            }
        """.trimIndent()
        return write(dir.resolve("build/gokt/request.json"), text + "\n")
    }

    private fun tree(dir: Path): Map<String, String> =
        Files.walk(dir).use { s -> s.filter { Files.isRegularFile(it) }.toList() }.associate { dir.relativize(it).toString() to Files.readString(it) }

    @Test
    fun `the cli jar names the request format it reads`() {
        val text = CompileMain::class.java.getResourceAsStream("/" + CompileRequest.FORMAT_RESOURCE)!!.use { it.readBytes().toString(Charsets.UTF_8) }
        assertEquals(CompileRequest.FORMAT.toString(), text.trim())
    }

    @Test
    fun `a request compiles what gokt build compiles, reads no gokt_yaml and answers with the targets`(@TempDir tmp: Path) {
        val viaBuild = project(tmp.resolve("build"))
        write(viaBuild.resolve("gokt.yaml"), "program: tool\n")
        val log = Captured()
        assertEquals(0, TestBuild.build(viaBuild, log.stream, env = env, noCache = true).exitCode, log.toString())

        val viaRequest = project(tmp.resolve("request"))
        // the JVM must not read gokt.yaml: a broken one changes nothing, the request's program wins
        write(viaRequest.resolve("gokt.yaml"), "source: elsewhere\nprogram: wrong\nfrob: 1\n")
        val err = Captured()
        // the stubs of the same sources: `gokt bind` here would read the broken gokt.yaml (the native gokt resolves, not the JVM)
        assertEquals(0, CompileMain.run(request(viaRequest, "tool", tests = false, stubs = stubsOf(viaBuild)), err.stream, env), err.toString())
        assertEquals("", err.toString())
        assertEquals(tree(viaBuild.resolve("gen")), tree(viaRequest.resolve("gen")), "the same gen/")
        assertFalse(Files.exists(viaRequest.resolve("build/gokt/last-build")), "the launcher records the build, not the JVM")
        val response = Files.readString(viaRequest.resolve("build/gokt/response.json"))
        assertEquals(
            "{\"format\":1,\"exit\":0,\"program\":\"gen/cmd/tool\",\"goPackage\":\"main\",\"toolchain\":${q(BuildInfo.version)},\"kotlin\":${q(BuildInfo.kotlin)},\"packages\":[" +
                "{\"kotlin\":\"app\",\"importPath\":\"example.com/req/gen/cmd/tool\",\"dir\":${q(viaRequest.resolve("gen/cmd/tool").toString())}}," +
                "{\"kotlin\":\"app.util\",\"importPath\":\"example.com/req/gen/app/util\",\"dir\":${q(viaRequest.resolve("gen/app/util").toString())}}]}\n",
            response,
        )
        // the tests: _test.go next to the code they test, as gokt build --tests writes them
        assertEquals(0, TestBuild.build(viaBuild, log.stream, env = env, noCache = true, tests = true).exitCode, log.toString())
        assertEquals(0, CompileMain.run(request(viaRequest, "tool", tests = true, stubs = stubsOf(viaBuild)), err.stream, env), err.toString())
        assertTrue(Files.isRegularFile(viaRequest.resolve("gen/app/util/UtilTest_test.go")) || tree(viaRequest.resolve("gen")).keys.any { it.endsWith("_test.go") })
        assertEquals(tree(viaBuild.resolve("gen")), tree(viaRequest.resolve("gen")), "the same gen/ with the tests")
    }

    @Test
    fun `an export request compiles into the stage with the export targets, as gokt export does (P-252b)`(@TempDir tmp: Path) {
        val dir = project(tmp.resolve("x"))
        val stage = dir.resolve("build/gokt/export")
        for ((linePaths, label) in listOf("relative" to "with //line", "none" to "--no-line")) {
            val err = Captured()
            val file = request(dir, null, tests = false, targets = "{\"export\": ${q(stage.toString())}}", linePaths = linePaths, exportCheck = true)
            assertEquals(0, CompileMain.run(file, err.stream, env), err.toString())
            val go = Files.readString(stage.resolve("app/util/Util.go"))
            assertEquals(linePaths == "relative", go.contains("//line "), "$label: $go")
            assertTrue(Files.isRegularFile(stage.resolve(".program/Main.go")), "the program's package goes to the hidden directory")
            assertFalse(Files.exists(dir.resolve("gen")), "an export writes no gen/")
            assertEquals(
                "{\"format\":1,\"exit\":0,\"program\":\"build/gokt/export/.program\",\"goPackage\":\"main\",\"toolchain\":${q(BuildInfo.version)},\"kotlin\":${q(BuildInfo.kotlin)},\"packages\":[" +
                    "{\"kotlin\":\"app\",\"importPath\":\"example.com/req/cmd/program\",\"dir\":${q(stage.resolve(".program").toString())}}," +
                    "{\"kotlin\":\"app.util\",\"importPath\":\"example.com/req/app/util\",\"dir\":${q(stage.resolve("app/util").toString())}}]}\n",
                Files.readString(dir.resolve("build/gokt/response.json")),
            )
        }
        // the export mode checks hold: an exported overload is an error
        write(dir.resolve("src/main/kotlin/app/util/Over.kt"), "package app.util\n\nfun show(n: Int): String = \"\" + n\n\nfun show(s: String): String = s\n")
        val err = Captured()
        assertEquals(1, CompileMain.run(request(dir, null, tests = false, targets = "{\"export\": ${q(stage.toString())}}", exportCheck = true), err.stream, env))
        assertTrue(err.toString().contains("Over.kt"), err.toString())
        val bad = Captured()
        assertEquals(2, CompileMain.run(request(dir, null, tests = false, targets = "{\"export\": \"rel\"}"), bad.stream, env))
        assertTrue(bad.toString().contains("'export' is not an absolute path: rel"), bad.toString())
        val other = Captured()
        assertEquals(2, CompileMain.run(request(dir, null, tests = false, targets = "\"elsewhere\""), other.stream, env))
        assertTrue(other.toString().contains("the targets elsewhere are not ones this toolchain writes"), other.toString())
    }

    @Test
    fun `a request that names the stubs compiles with them and binds nothing`(@TempDir tmp: Path) {
        // P-253: the native gokt bound the packages and wrote the stubs; here they come from a build on the command line
        val viaBuild = project(tmp.resolve("build"))
        val log = Captured()
        assertEquals(0, TestBuild.build(viaBuild, log.stream, env = env, noCache = true).exitCode, log.toString())
        val stubs = Files.walk(viaBuild.resolve("build/gokt/bindings")).use { s -> s.filter { it.toString().endsWith(".kt") }.sorted().toList() }
        assertTrue(stubs.isNotEmpty(), "the build bound go.strings")

        val viaRequest = project(tmp.resolve("request"))
        // no binder: a request that binds would fail with "the bind module is unknown"
        val noBinder = env.filterKeys { it != "GOKT_BIND_DIR" } + ("GOKT_BIND" to tmp.resolve("no-such-gokt-bind").toString())
        val err = Captured()
        assertEquals(0, CompileMain.run(request(viaRequest, null, tests = false, stubs = stubs), err.stream, noBinder), err.toString())
        assertEquals("", err.toString())
        assertEquals(tree(viaBuild.resolve("gen")), tree(viaRequest.resolve("gen")), "the same gen/")
        assertFalse(Files.exists(viaRequest.resolve("build/gokt/cache")), "no binding cache: nothing was bound")
        assertFalse(Files.exists(viaRequest.resolve("build/gokt/bindings")), "no stubs written: the launcher writes them")

    }

    @Test
    fun `a request without stubs is refused in one line that names both versions, and nothing is compiled or bound (P-260)`(@TempDir tmp: Path) {
        // a gokt of another version (or before P-253) leaves the member out; this toolchain has no binder of its own any more (ADR-0033 "Implemented: P-260")
        val dir = project(tmp.resolve("n"))
        val file = request(dir, null, tests = false, noStubs = true)
        val err = Captured()
        assertEquals(2, CompileMain.run(file, err.stream, env))
        val v = BuildInfo.goVersion
        assertEquals(
            "gokt: the compile request $file (gokt v9.9.9-test) names no Go binding stubs: this toolchain (gokotlin $v) compiles with the stubs of the native gokt of its own " +
                "version and binds nothing itself: use gokt $v (go install github.com/CaspianVahagn/gokotlin/gokt@$v)\n",
            err.toString(),
        )
        assertFalse(Files.exists(dir.resolve("gen")), "nothing compiled")
        assertFalse(Files.exists(dir.resolve("build/gokt/response.json")), "no response: the request is not one of this toolchain, as for another format")
        assertFalse(Files.exists(dir.resolve("build/gokt/cache")) || Files.exists(dir.resolve("build/gokt/bindings")), "nothing bound")
        // an export request without stubs alike, and through the warm worker
        val export = request(dir, null, tests = false, targets = "{\"export\": ${q(dir.resolve("build/gokt/export").toString())}}", noStubs = true)
        val err2 = Captured()
        assertEquals(2, CompileMain.run(export, err2.stream, env))
        assertTrue(err2.toString().contains("names no Go binding stubs"), err2.toString())
        assertEquals(2, WorkerEntry.run(listOf(CompileMain.WORKER_KIND, dir.relativize(file).toString()), dir.toString(), env))
        assertFalse(Files.exists(dir.resolve("gen")) || Files.exists(dir.resolve("build/gokt/export")), "nothing compiled")
    }

    @Test
    fun `the worker runs a compile request as a request of its own kind`(@TempDir tmp: Path) {
        val dir = project(tmp.resolve("w"))
        val file = request(dir, null, tests = false)
        assertEquals(0, WorkerEntry.run(listOf(CompileMain.WORKER_KIND, dir.relativize(file).toString()), dir.toString(), env))
        assertTrue(Files.isRegularFile(dir.resolve("gen/cmd/app/Main.go")), "the program is named after its package without program:")
        assertTrue(Files.readString(dir.resolve("build/gokt/response.json")).contains("\"program\":\"gen/cmd/app\""))
    }

    @Test
    fun `a layout problem of the parse is exit 1 with the JVM's message and a response without targets`(@TempDir tmp: Path) {
        val dir = project(tmp.resolve("two"))
        val stubs = stubsOf(dir)
        write(dir.resolve("src/main/kotlin/app/util/Other.kt"), "package app.util\n\nfun main() {}\n")
        val err = Captured()
        assertEquals(1, CompileMain.run(request(dir, null, tests = false, stubs = stubs), err.stream, env))
        assertTrue(err.toString().startsWith("gokt: several files declare fun main (a project is one program, whatever their Kotlin packages):\n"), err.toString())
        assertEquals("{\"format\":1,\"exit\":1,\"program\":null,\"goPackage\":null,\"toolchain\":${q(BuildInfo.version)},\"kotlin\":${q(BuildInfo.kotlin)},\"packages\":[]}\n", Files.readString(dir.resolve("build/gokt/response.json")))
        assertFalse(Files.exists(dir.resolve("gen")))
    }

    @Test
    fun `a request of another format or a damaged one is refused in one line`(@TempDir tmp: Path) {
        val dir = project(tmp.resolve("f"))
        val err = Captured()
        assertEquals(2, CompileMain.run(request(dir, null, tests = false, format = 2), err.stream, env))
        assertEquals(
            "gokt: this toolchain (gokotlin ${BuildInfo.goVersion}) reads compile requests of format 1; the request is format 2, written by gokt v9.9.9-test: use gokt ${BuildInfo.goVersion}\n",
            err.toString(),
        )
        assertFalse(Files.exists(dir.resolve("gen")), "nothing compiled")
        val bad = write(dir.resolve("build/gokt/bad.json"), "{\"format\": 1, \"gokt\": \"v1\", \"command\": \"export\"}")
        val err2 = Captured()
        assertEquals(2, CompileMain.run(bad, err2.stream, env))
        assertEquals("gokt: the compile request $bad (format 1, gokt v1): the command 'export' is not one this toolchain runs (compile)\n", err2.toString())
        val err3 = Captured()
        assertEquals(2, CompileMain.run(write(dir.resolve("build/gokt/broken.json"), "{"), err3.stream, env))
        assertTrue(err3.toString().startsWith("gokt: the compile request ") && err3.toString().lines().size == 2, err3.toString())
        val err4 = Captured()
        assertEquals(2, CompileMain.run(dir.resolve("missing.json"), err4.stream, env))
        assertTrue(err4.toString().startsWith("gokt: cannot read the compile request "), err4.toString())
    }
}
