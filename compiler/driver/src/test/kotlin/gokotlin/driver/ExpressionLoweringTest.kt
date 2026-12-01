package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** S1-02 / S1-01: shape of the generated Go for the expression -> statement lowering and the primitive operators. */
class ExpressionLoweringTest {
    private fun go(dir: Path, source: String): String {
        val src = dir.resolve("src").also { Files.createDirectories(it) }.resolve("t.kt")
        Files.writeString(src, source)
        val r = Driver.compile(listOf(src), dir.resolve("out"), dir)
        assertTrue(r.ok, r.diagnostics.toString())
        return Files.readAllLines(dir.resolve("out/t.go")).filterNot { it.startsWith("//line") }.joinToString("\n")
    }

    private fun body(code: String, fn: String): String = code.substringAfter("func $fn(").substringBefore("\n}\n")

    @Test
    fun `if as initializer uses one temporary assigned in each branch`(@TempDir dir: Path) {
        val code = go(dir, "fun f(x: Int): String {\n    val s = if (x > 0) \"pos\" else \"neg\"\n    return s\n}\n")
        val f = body(code, "f")
        assertTrue("var _t1 string\n\tif x > 0 {\n\t\t_t1 = \"pos\"\n\t} else {\n\t\t_t1 = \"neg\"\n\t}\n\ts := _t1" in f, f)
    }

    @Test
    fun `if as a statement allocates no temporary`(@TempDir dir: Path) {
        val code = go(dir, "fun f(x: Int) {\n    if (x > 0) println(1) else println(2)\n    when {\n        x < 0 -> println(3)\n        else -> println(4)\n    }\n}\n")
        assertFalse("_t" in code, code)
    }

    @Test
    fun `Nothing branch assigns nothing`(@TempDir dir: Path) {
        val code = go(dir, "fun f(c: Boolean): Int {\n    val v = if (c) 1 else return 2\n    return v\n}\n")
        val f = body(code, "f")
        assertTrue("} else {\n\t\treturn 2\n\t}" in f, f)
    }

    @Test
    fun `earlier impure operand is spilled before a hoisted if, pure ones are not`(@TempDir dir: Path) {
        val code = go(dir, "fun a(): Int = 1\nfun g(x: Int, y: Int): Int = x + y\nfun f(c: Boolean, k: Int): Int {\n    val p = g(k, if (c) 1 else 2)\n    return g(a(), if (c) 1 else 2) + p\n}\n")
        val f = body(code, "f")
        assertTrue("g(k, _t1)" in f, f)
        assertTrue("_t2 := a()" in f && "g(_t2, _t3)" in f, f)
    }

    @Test
    fun `else if chain shares one temporary`(@TempDir dir: Path) {
        val code = go(dir, "fun f(x: Int): Int {\n    val v = if (x < 0) 1 else if (x == 0) 2 else 3\n    return v\n}\n")
        assertEquals(1, Regex("var _t\\d+").findAll(body(code, "f")).count(), code)
    }

    @Test
    fun `every temporary is used`(@TempDir dir: Path) {
        for (case in listOf("expr_if", "expr_when", "expr_order")) {
            val src = Path.of("../..").toAbsolutePath().normalize().resolve("tests/golden/$case.kt")
            val r = Driver.compile(listOf(src), dir.resolve(case), dir)
            assertTrue(r.ok, r.diagnostics.toString())
            val text = Files.readString(dir.resolve("$case/$case.go"))
            for (fn in text.split("\nfunc ").drop(1)) {
                for (t in Regex("_t\\d+").findAll(fn).map { it.value }.toSet()) {
                    assertTrue(Regex("\\b$t\\b").findAll(fn).count() >= 2, "$case: $t declared but never used in\n$fn")
                }
            }
        }
    }

    @Test
    fun `while with a statement-needing condition re-evaluates it every iteration`(@TempDir dir: Path) {
        val code = go(dir, "fun f(): Int {\n    var i = 0\n    while (if (i < 3) true else false) { i = i + 1 }\n    return i\n}\n")
        val f = body(code, "f")
        assertTrue("for {\n\t\tvar _t1 bool" in f && "if !_t1 {\n\t\t\tbreak" in f, f)
    }

    @Test
    fun `primitive operators become Go operators and conversions`(@TempDir dir: Path) {
        val code = go(
            dir,
            "fun f(a: Int, l: Long, c: Char, d: Double): Int {\n" +
                "    val x: Long = a.toLong() * 2\n    val y = a + l\n    val u = a ushr 3\n    val v = l ushr 3\n    val z = c + 1\n" +
                "    val m = d % 2.0\n    var n = 0\n    n++\n    n += 2\n    return c.code + u + (a shl 1) + n + m.toInt() + (v + x + y + z.code).toInt()\n}\n",
        )
        for (want in listOf("x := int64(a) * 2", "y := int64(a) + l", "u := int(uint(a) >> 3)", "v := int64(uint64(l) >> 3)", "z := c + 1", "m := math.Mod(d, 2.0)", "n++", "n += 2", "int(c)", "a<<1")) {
            assertTrue(want in code, "missing `$want` in\n$code")
        }
    }

    @Test
    fun `Char passed as Any is reported, not printed as a number`(@TempDir dir: Path) {
        val src = dir.resolve("src").also { Files.createDirectories(it) }.resolve("c.kt")
        Files.writeString(src, "fun main() {\n    println('a')\n}\n")
        val r = Driver.compile(listOf(src), dir.resolve("out"), dir)
        assertEquals(1, r.exitCode)
        assertTrue(r.diagnostics.any { "Char passed as Any?" in it }, r.diagnostics.toString())
    }
}
