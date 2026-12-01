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
        val (r, out) = compileText(dir, "bad.kt", "class Outer {\n    inner class A\n}\n\nfun main() {\n    val x = try { 1 } finally { println() }\n    println(x)\n}\n")
        assertEquals(1, r.exitCode)
        assertTrue(r.diagnostics.any { it.startsWith("src/bad.kt:1:1: error: unsupported: nested class in Outer") }, r.diagnostics.toString())
        assertTrue(r.diagnostics.any { it.startsWith("src/bad.kt:6:13: error: unsupported: Try") }, r.diagnostics.toString())
        assertTrue(!Files.exists(out.resolve("bad.go")))
    }

    @Test
    fun `frontend errors give exit code 1`(@TempDir dir: Path) {
        val (r, _) = compileText(dir, "e.kt", "fun main() { val x: Int = \"s\" }\n")
        assertEquals(1, r.exitCode)
        assertTrue(r.diagnostics.single { "error" in it }.startsWith("src/e.kt:"), r.diagnostics.toString())
    }
}
