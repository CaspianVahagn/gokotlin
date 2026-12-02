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
        Driver.compile(listOf(repo.resolve("tests/golden/fib.kt")), a, repo)
        Driver.compile(listOf(repo.resolve("tests/golden/fib.kt")), b, repo)
        assertEquals(Files.readString(a.resolve("fib.go")), Files.readString(b.resolve("fib.go")))
    }

    @Test
    fun `unsupported constructs become diagnostics with positions, not crashes`(@TempDir dir: Path) {
        val (r, out) = compileText(dir, "bad.kt", "class Outer {\n    inner class A\n}\n\nfun main() {\n    class Local\n    println(Local())\n}\n")
        assertEquals(1, r.exitCode)
        assertTrue(r.diagnostics.any { it.startsWith("src/bad.kt:1:1: error: unsupported: nested class in Outer") }, r.diagnostics.toString())
        assertTrue(r.diagnostics.any { it.startsWith("src/bad.kt:6:5: error: unsupported: local class Local") }, r.diagnostics.toString())
        assertTrue(!Files.exists(out.resolve("bad.go")))
    }

    @Test
    fun `frontend errors give exit code 1`(@TempDir dir: Path) {
        val (r, _) = compileText(dir, "e.kt", "fun main() { val x: Int = \"s\" }\n")
        assertEquals(1, r.exitCode)
        assertTrue(r.diagnostics.single { "error" in it }.startsWith("src/e.kt:"), r.diagnostics.toString())
    }

    @Test
    fun `GoTag on a private property is a warning, the tag is not written and go vet is clean (S5-09)`(@TempDir dir: Path) {
        val (r, out) = compileText(dir, "t.kt", "import gokotlin.GoTag\n\nclass Holder(@GoTag(\"json:\\\"h\\\"\") private val h: Int) {\n    fun get() = h\n}\n\nfun main() {\n    println(Holder(1).get())\n}\n")
        assertEquals(0, r.exitCode, r.diagnostics.toString())
        assertTrue(r.diagnostics.any { it.startsWith("src/t.kt:3:") && " warning: @GoTag on 'h' is ignored" in it }, r.diagnostics.toString())
        assertTrue(!Files.readString(out.resolve("t.go")).contains("json:"), "the tag must not be written")
        Files.writeString(out.resolve("go.mod"), "module t\n\ngo 1.27\n\nrequire github.com/gokotlin/gokotlin/rt v0.0.0\n\nreplace github.com/gokotlin/gokotlin/rt => ${repo.resolve("rt")}\n")
        val pb = ProcessBuilder("go", "vet", ".").directory(out.toFile()).redirectErrorStream(true)
        pb.environment()["GOWORK"] = "off"; pb.environment()["GOFLAGS"] = "-mod=mod"
        val p = pb.start()
        val text = p.inputStream.readBytes().toString(Charsets.UTF_8)
        assertEquals(0, p.waitFor(), text)
    }
}
