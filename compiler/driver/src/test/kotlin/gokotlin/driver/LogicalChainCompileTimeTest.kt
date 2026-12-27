package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration

/**
 * P-326 (MK-03): the expression -> statement lowering asked at every level of a `||` / `&&` chain whether the operands below need statements and then walked
 * them again, so the work doubled per operand (22 operands 9 s, 24: 35 s, goldmark's 29 did not finish). Each source here compiles in about a second
 * now (frontend and gofmt included); the bound is generous so a loaded machine does not fail it, and a regression (minutes) does. The timing table: [LogicalChainTimingBench].
 */
class LogicalChainCompileTimeTest {
    @Test
    fun `long logical chains and long range whens compile in bounded time`(@TempDir dir: Path) {
        // the first compiles of a JVM load and JIT the frontend: not part of the bound
        for (kind in listOf("or", "mixedValue")) compile(dir, "warm-$kind", LogicalChainSources.source(kind, 4))
        for ((kind, n) in listOf("or" to 64, "and" to 64, "orHoist" to 64, "when" to 200, "orWhen" to 64, "while" to 64, "mixed" to 64, "mixedValue" to 64)) {
            val t = System.nanoTime()
            assertTimeoutPreemptively(Duration.ofSeconds(20), { compile(dir, "$kind$n", LogicalChainSources.source(kind, n)) }, { "$kind with $n operands" })
            println("P-326 $kind n=$n: ${(System.nanoTime() - t) / 1_000_000} ms")
        }
    }

    private fun compile(dir: Path, name: String, text: String) {
        val src = dir.resolve("src-$name").also { Files.createDirectories(it) }.resolve("t.kt").also { Files.writeString(it, text) }
        val r = Driver.compile(listOf(src), dir.resolve("out-$name"), dir)
        assertTrue(r.ok, "$name: ${r.diagnostics}")
    }
}
