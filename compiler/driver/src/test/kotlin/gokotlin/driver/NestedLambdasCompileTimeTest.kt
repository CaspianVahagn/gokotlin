package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration

/**
 * P-829: `SelectValueLowering` transformed the last statement of every block with a value twice. An inlined call is several such blocks, so each one around an expression
 * multiplied the work: `map { a -> a.let { it.map { .. } } }` took 1 minute with two levels and did not end with three. Each source here compiles in the time of a small
 * program now, whatever its depth; the bound is generous, so that a loaded machine does not fail it, and work that doubles again does.
 */
class NestedLambdasCompileTimeTest {
    @Test
    fun `nested lambdas of inlined functions compile in bounded time`(@TempDir dir: Path) {
        compile(dir, "warm", source("let", 1)) // the first compile of a JVM loads and JITs the frontend: not part of the bound
        for ((kind, n) in listOf("let" to 6, "nullableLet" to 6, "map" to 8, "run" to 12, "select" to 8)) {
            val t = System.nanoTime()
            assertTimeoutPreemptively(Duration.ofSeconds(30), { compile(dir, "$kind$n", source(kind, n)) }, { "$kind, $n levels" })
            println("P-829 $kind n=$n: ${(System.nanoTime() - t) / 1_000_000} ms")
        }
    }

    private fun source(kind: String, n: Int): String =
        if (kind == "select") "fun main() {\n    val ch = Chan<Int>(9)\n    repeat(9) { ch.send(it) }\n    val x = ${selects(n)}\n    println(x)\n}\n"
        else "fun main() { println(${nested(kind, n)}) }\n"

    /** `list.map { .. }` with [n] levels of `v.let { it.map { .. } }` (or what [kind] names) in the lambda. */
    private fun nested(kind: String, n: Int): String {
        var type = "Int"
        repeat(n) { type = if (kind == "nullableLet") "List<$type>?" else "List<$type>" }
        fun level(k: Int): String = if (k == 0) "1" else when (kind) {
            "let" -> "v$k.let { it.map { v${k - 1} -> ${level(k - 1)} } }"
            "nullableLet" -> "v$k?.let { it.map { v${k - 1} -> ${level(k - 1)} } }"
            "map" -> "v$k.map { v${k - 1} -> ${level(k - 1)} }"
            else -> "run { ${level(k - 1)} }"
        }
        return "listOf<$type>().map { v$n -> ${level(n)} }"
    }

    private fun selects(n: Int): String = if (n == 0) "1" else "select<Int> { onReceive(ch) { a$n -> a$n + ${selects(n - 1)} } }"

    private fun compile(dir: Path, name: String, text: String) {
        val src = dir.resolve("src-$name").also { Files.createDirectories(it) }.resolve("t.kt").also { Files.writeString(it, text) }
        val r = Driver.compile(listOf(src), dir.resolve("out-$name"), dir)
        assertTrue(r.ok, "$name: ${r.diagnostics}")
    }
}
