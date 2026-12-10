package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class DriverTest {
    private val repo: Path = Path.of("../..").toAbsolutePath().normalize() // test working dir is compiler/driver

    private fun compileText(dir: Path, name: String, source: String): Pair<CompileResult, Path> {
        val src = dir.resolve("src").also { Files.createDirectories(it) }.resolve(name)
        Files.writeString(src, source)
        val out = dir.resolve("out")
        return Driver.compile(listOf(src), out, dir) to out
    }

    @Test
    fun `output is deterministic`(@TempDir dir: Path) {
        val a = dir.resolve("a"); val b = dir.resolve("b")
        Driver.compile(listOf(caseSource("golden", "fib")), a, repo)
        Driver.compile(listOf(caseSource("golden", "fib")), b, repo)
        assertEquals(Files.readString(a.resolve("fib.go")), Files.readString(b.resolve("fib.go")))
    }

    @Test
    fun `unsupported constructs become diagnostics with positions, not crashes`(@TempDir dir: Path) {
        val (r, out) = compileText(dir, "bad.kt", "class Outer {\n    inner class A\n}\n\nfun main() {\n    class Local\n    println(Local())\n}\n")
        assertEquals(1, r.exitCode)
        assertTrue(r.diagnostics.any { it.startsWith("src/bad.kt:2:5: error: unsupported: inner class A") }, r.diagnostics.toString())
        assertTrue(r.diagnostics.any { it.startsWith("src/bad.kt:6:5: error: unsupported: local class Local") }, r.diagnostics.toString())
        assertTrue(!Files.exists(out.resolve("bad.go")))
    }

    @Test
    fun `no diagnostic of a stdlib file is printed, whatever the program uses of the stdlib (Q28)`(@TempDir dir: Path) {
        val raw = gokotlin.frontend.FrontendBridge.analyze(listOf(dir.resolve("src").also { Files.createDirectories(it) }.resolve("w.kt").also {
            Files.writeString(it, "fun main() {\n    val a = arrayOf(1, 2, 3)\n    val l = mutableListOf(\"a\")\n    val m = mutableMapOf(1 to \"x\")\n    println(a.size + l.size + m.size)\n    val s: Int = \"no\"\n}\n")
        }), gokotlin.frontend.FrontendOptions(root = dir)).diagnostics
        val (r, _) = compileText(dir, "w.kt", Files.readString(dir.resolve("src/w.kt")))
        assertEquals(1, r.exitCode)
        assertTrue(r.diagnostics.none { it.contains("<stdlib>") }, r.diagnostics.toString())
        assertTrue(r.diagnostics.any { it.startsWith("src/w.kt:6:") }, "the user's own error is still reported: ${r.diagnostics}")
        assertTrue(raw.any { it.file?.startsWith("<stdlib>/") != true }, "sanity: the frontend ran")
    }

    @Test
    fun `on a name clash the type keeps its name and the warning names the function, who holds the name and GoName (P-163)`(@TempDir dir: Path) {
        val (r, out) = compileText(dir, "c.kt", "fun pipeline(n: Int): Pipeline = Pipeline(n)\n\nclass Pipeline(val n: Int)\n\nfun config() = config + 1\n\nval config = 1\n\n@gokotlin.GoName(\"MakeSink\") fun sink() = Sink()\n\nclass Sink\n\nfun main() {\n    println(pipeline(config()).n)\n    println(sink())\n}\n")
        assertEquals(0, r.exitCode, r.diagnostics.toString())
        val rule = "(on a clash a type keeps its name, then a property, then a function); choose its Go name with @GoName(\"...\")"
        assertEquals(listOf(
            "src/c.kt:1:1: warning: function `pipeline` is `Pipeline_2` in Go: `Pipeline` is taken by class `Pipeline` $rule",
            "src/c.kt:5:1: warning: function `config` is `Config_2` in Go: `Config` is taken by property `config` $rule",
        ), r.diagnostics.filter { "warning" in it }, r.diagnostics.toString())
        val go = Files.readString(out.resolve("c.go"))
        assertTrue("type Pipeline struct" in go && "func Pipeline_2(n int) *Pipeline" in go && "var Config = 1" in go && "func MakeSink() *Sink" in go && "type Sink struct" in go, go)
    }

    @Test
    fun `frontend errors give exit code 1`(@TempDir dir: Path) {
        val (r, _) = compileText(dir, "e.kt", "fun main() { val x: Int = \"s\" }\n")
        assertEquals(1, r.exitCode)
        assertTrue(r.diagnostics.single { "error" in it }.startsWith("src/e.kt:"), r.diagnostics.toString())
    }

    @Test
    fun `GoTag on a private property is a warning, the tag is not written and go vet is clean (S5-09)`(@TempDir dir: Path) {
        val (r, out) = compileText(dir, "t.kt", "import gokotlin.GoTag\n\nclass Holder(@GoTag(\"json\", \"h\") private val h: Int) {\n    fun get() = h\n}\n\nfun main() {\n    println(Holder(1).get())\n}\n")
        assertEquals(0, r.exitCode, r.diagnostics.toString())
        assertTrue(r.diagnostics.any { it.startsWith("src/t.kt:3:") && " warning: @GoTag on 'h' is ignored" in it }, r.diagnostics.toString())
        assertTrue(!Files.readString(out.resolve("t.go")).contains("json:"), "the tag must not be written")
        Files.writeString(out.resolve("go.mod"), "module t\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        val pb = ProcessBuilder("go", "vet", ".").directory(out.toFile()).redirectErrorStream(true)
        pb.environment()["GOWORK"] = "off"; pb.environment()["GOFLAGS"] = "-mod=mod"
        val p = pb.start()
        val text = p.inputStream.readBytes().toString(Charsets.UTF_8)
        assertEquals(0, p.waitFor(), text)
    }
}
