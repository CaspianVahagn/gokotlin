package gokotlin.driver

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-326 (MK-03): wall time of a compile per length of a `||` chain of range checks and of a `when` with range conditions, so the growth is visible. Run:
 * `GOKT_CHAIN_BENCH=10,14,18,22 ./gradlew :compiler:driver:test --rerun --tests '*LogicalChainTimingBench*' -i`. Not a regression test (that is
 * [LogicalChainCompileTimeTest]): skipped unless the variable is set. `GOKT_CHAIN_KINDS=or,when` picks shapes ([LogicalChainSources.KINDS]),
 * `GOKT_CHAIN_BENCH_OUT=<dir>` keeps the Go of every source there (to compare the output of two compilers).
 */
@EnabledIfEnvironmentVariable(named = "GOKT_CHAIN_BENCH", matches = "[\\d,]+")
class LogicalChainTimingBench {
    private val sizes = System.getenv("GOKT_CHAIN_BENCH").split(',').map { it.toInt() }

    @Test
    fun bench(@TempDir dir: Path) {
        Driver.compile(listOf(write(dir, "warm", "fun main() { println(1) }\n")), dir.resolve("warm-out"), dir) // a warm frontend: the table shows the lowering's growth
        for (kind in System.getenv("GOKT_CHAIN_KINDS")?.split(',') ?: LogicalChainSources.KINDS) for (n in sizes) {
            val src = write(dir, "$kind$n", LogicalChainSources.source(kind, n))
            val t = System.nanoTime()
            val r = Driver.compile(listOf(src), dir.resolve("out-$kind$n"), dir)
            println("BENCH $kind n=$n: ${(System.nanoTime() - t) / 1_000_000} ms ok=${r.ok}")
            if (r.ok) System.getenv("GOKT_CHAIN_BENCH_OUT")?.let { keep -> Path.of(keep).also(Files::createDirectories).let { Files.copy(dir.resolve("out-$kind$n/t.go"), it.resolve("$kind$n.go"), java.nio.file.StandardCopyOption.REPLACE_EXISTING) } }
        }
    }

    private fun write(dir: Path, name: String, text: String): Path =
        dir.resolve("src-$name").also { Files.createDirectories(it) }.resolve("t.kt").also { Files.writeString(it, text) }
}

/** Kotlin sources with long `||` chains and `when`s of range conditions (P-326). */
object LogicalChainSources {
    val KINDS = listOf("or", "and", "orCalls", "orHoist", "when", "commaWhen", "orWhen", "while", "constSwitch", "mixed", "mixedValue", "elseIf")

    /** A program with a function `f` of shape [kind] ([KINDS], each explained at its case) of [n] operands or branches. */
    fun source(kind: String, n: Int): String = buildString {
        when (kind) {
            "or" -> {
                append("fun f(r: Int): Boolean =\n")
                append((0 until n).joinToString(" ||\n") { i -> if (i % 2 == 0) "    r >= ${i * 10} && r <= ${i * 10 + 5}" else "    r in ${i * 10}..${i * 10 + 5}" })
                append("\n")
            }
            "and" -> {
                append("fun f(r: Int): Boolean =\n")
                append((0 until n).joinToString(" &&\n") { i -> if (i % 2 == 0) "    (r < ${i * 10} || r > ${i * 10 + 5})" else "    r !in ${i * 10}..${i * 10 + 5}" })
                append("\n")
            }
            // upstream's IsSpaceDiscardingUnicodeRune: a `||` of calls
            "orCalls" -> {
                append("private fun inRange(r: Int, a: Int, b: Int): Boolean = r >= a && r <= b\n\n")
                append("fun f(r: Int): Boolean =\n")
                append((0 until n).joinToString(" ||\n") { i -> "    inRange(r, ${i * 10}, ${i * 10 + 5})" })
                append("\n")
            }
            // the last operand needs statements: the chain is no Go `||` any more
            "orHoist" -> {
                append("fun f(r: Int): Boolean =\n")
                append((0 until n).joinToString(" ||\n") { i -> "    r in ${i * 10}..${i * 10 + 5}" })
                append(" ||\n    (if (r > 1000) r % 2 == 0 else r == -1)\n")
            }
            "when" -> {
                append("fun f(r: Int): String = when (r) {\n")
                for (i in 0 until n) append("    in ${i * 10}..${i * 10 + 5} -> \"b$i\"\n")
                append("    else -> \"none\"\n}\n")
            }
            // upstream's EastAsianWidth as a `when` with a subject: one branch lists most conditions
            "commaWhen" -> {
                append("fun f(r: Int): String = when (r) {\n")
                append("    0, in 1..2 -> \"F\"\n")
                append("    ${(1..n).joinToString(", ") { j -> "in ${j * 10}..${j * 10 + 5}" }} -> \"W\"\n")
                append("    else -> \"none\"\n}\n")
            }
            // the same without a subject: the branch condition is one `||`
            "orWhen" -> {
                append("fun f(r: Int): String = when {\n")
                append("    r == 0 || (1 <= r && r <= 2) -> \"F\"\n")
                append("    ${(1..n).joinToString(" ||\n        ") { j -> "(${j * 10} <= r && r <= ${j * 10 + 5})" }} -> \"W\"\n")
                append("    else -> \"none\"\n}\n")
            }
            // a long condition of a `while` (the loop asks whether its condition needs statements)
            "while" -> {
                append("fun f(r: Int): String {\n    var n = r\n    var k = 0\n")
                append("    while (n >= 0 && (${(0 until n).joinToString(" || ") { i -> "n in ${i * 100}..${i * 100 + 9}" }})) {\n        n -= 100\n        k++\n    }\n")
                append("    return \"\$k\"\n}\n")
            }
            // constant conditions: a Go `switch`
            "constSwitch" -> {
                append("fun f(r: Int): String = when (r) {\n")
                for (i in 0 until n) append("    ${i * 4}, ${i * 4 + 1}, ${i * 4 + 2} -> \"b$i\"\n")
                append("    else -> \"none\"\n}\n")
            }
            // operands of every kind: nested `&&` in `||`, a negation, an inlined lambda (statements), an elvis (statements), a call; as a return value
            "mixed" -> {
                append("private val xs = listOf(1, 2, 3)\n\nprivate fun g(r: Int): Boolean = r == 42\n\n")
                append("fun h(r: Int, s: String?): Boolean =\n")
                append((0 until n).joinToString(" ||\n") { i -> "    " + mixedOperand(i) })
                append("\n\nfun f(r: Int): Boolean = h(r, if (r > 5) \"abc\" else null)\n")
            }
            // the same as an operand of a call and as the condition of an `if`
            "mixedValue" -> {
                append("private val xs = listOf(1, 2, 3)\n\nprivate fun g(r: Int): Boolean = r == 42\n\n")
                append("fun h(r: Int, s: String?): String {\n    val b = ${(0 until n).joinToString(" && ") { i -> "!(" + mixedOperand(i) + ")" }}\n")
                append("    if (${(0 until n).joinToString(" || ") { i -> mixedOperand(i) }}) return \"yes \$b\"\n")
                append("    return listOf(b, ${(0 until n).joinToString(" || ") { i -> mixedOperand(n - 1 - i) }}).toString()\n}\n")
                append("\nfun f(r: Int): String = h(r, if (r > 5) \"abc\" else null)\n")
            }
            // an `else if` chain is a `when` nested in the `else` of the one before (not a logical chain): as a value, and with a branch that needs statements
            "elseIf" -> {
                append("private val xs = listOf(1, 2, 3)\n\nfun f(r: Int): String {\n    val s = ")
                append((0 until n).joinToString(" else ") { i -> if (i % 7 == 3) "if (xs.any { it == r - $i }) \"b$i\"" else "if (r in ${i * 10}..${i * 10 + 5}) \"b$i\"" })
                append(" else \"none\"\n    return s\n}\n")
            }
            else -> error(kind)
        }
        append("\nfun main() {\n    println(f(3))\n    println(f(7))\n}\n")
    }

    private fun mixedOperand(i: Int): String = when (i % 5) {
        0 -> "r in ${i * 10}..${i * 10 + 5}"
        1 -> "(r == $i || r == ${i + 1}) && r != 7"
        2 -> "xs.any { it == r + $i }"
        3 -> "(s?.length ?: 0) == $i"
        else -> "!g(r + $i)"
    }
}
