package gokotlin.frontend

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/**
 * S0-09c, P-514: the tripwire on what the frontend folds in a `const val`. Kotlin computes with 32-bit `Int` and `UInt`, both have 64 bits here (D1, D3), so a function that it
 * folds must be one that [IntConstRewriter] computes again, or one whose result is the same in both. From Kotlin 2.5 on the functions are in a table (`canEvalOp`), used when
 * `IntrinsicConstEvaluation` is on. The test calls every function of that table on integers in a `const val`, in one program: a new function of the table, or the feature
 * switched on, changes the set that is accepted.
 */
class ConstEvaluationTableTest {
    @TempDir
    lateinit var dir: Path

    private val integers = mapOf("BYTE" to "b", "SHORT" to "s", "INT" to "i", "LONG" to "l", "UBYTE" to "ub", "USHORT" to "us", "UINT" to "ui", "ULONG" to "ul")
    private val others = mapOf("DOUBLE" to "d", "FLOAT" to "f", "CHAR" to "c", "BOOLEAN" to "z", "STRING" to "t", "ANY" to "i")
    private val prelude = """
        const val b: Byte = 5; const val s: Short = 5; const val i: Int = 5; const val l: Long = 5; const val ub: UByte = 5u; const val us: UShort = 5u; const val ui: UInt = 5u
        const val ul: ULong = 5uL; const val d: Double = 5.0; const val f: Float = 5f; const val c: Char = 'c'; const val z: Boolean = true; const val t: String = "5"
    """.trimIndent()

    /** The entries of Kotlin's table (`kotlin/Int.plus(INT, LONG)`) with an integer among the operands, as calls. */
    private fun calls(): Map<String, String> {
        val table = Class.forName("org.jetbrains.kotlin.resolve.constants.evaluate.OperationsMapGeneratedKt").getDeclaredField("knownOps").also { it.isAccessible = true }.get(null) as Set<*>
        assertTrue(table.size > 500, "the table of the evaluator has ${table.size} entries")
        val entry = Regex("""kotlin/(?:\w+/)*(?:\w+\.)?(\w+)\((\w+)(?:, (\w+))?\)""")
        val values = integers + others
        return table.map { it as String }.sorted().filterNot { it.startsWith("kotlin/internal/") }.mapNotNull { e ->
            val (name, a, b) = (entry.matchEntire(e) ?: error("unexpected entry $e")).destructured
            if (a !in integers && b !in integers) null else e to "${values.getValue(a)}.$name(${if (b.isEmpty()) "" else values.getValue(b)})"
        }.toMap()
    }

    private fun refused(entries: List<Pair<String, String>>): Set<Int> {
        val text = prelude + "\n" + entries.withIndex().joinToString("\n") { (n, e) -> "const val x$n = ${e.second}" } + "\n"
        val r = FrontendBridge.analyze(listOf(dir.resolve("c.kt").also { it.writeText(text) }), FrontendOptions(root = dir))
        return r.diagnostics.filter { it.severity == Severity.ERROR }.mapTo(HashSet()) { assertTrue(it.line > 2, it.render()); it.line - 3 }
    }

    @Test
    fun `the functions on integers that a const val may call`() {
        var left = calls().toList()
        // the frontend's own errors first; those of IntConstRewriter (what it cannot compute with 64 bits) are reported when there are none
        while (true) { val bad = refused(left); if (bad.isEmpty()) break; left = left.filterIndexed { n, _ -> n !in bad } }
        val accepted = left.groupBy({ it.first.substringBefore('(').substringAfterLast('.').substringAfterLast('/') }, { it.first.substringAfter('(').substringBefore(',').substringBefore(')') })
            .map { (name, on) -> "$name: ${on.distinct().sorted().joinToString(" ")}" }.sorted()
        // no unsigned receiver, and of the others what IntConstRewriter computes, or what is exact in 32 bits as well (`toDouble`, the `Long` ones of `mod` and `floorDiv`)
        val expected = """
            and: INT LONG
            div: BYTE DOUBLE FLOAT INT LONG SHORT
            floorDiv: LONG
            inv: INT LONG
            minus: BYTE CHAR DOUBLE FLOAT INT LONG SHORT
            mod: LONG
            or: INT LONG
            plus: BYTE CHAR DOUBLE FLOAT INT LONG SHORT
            rem: BYTE DOUBLE FLOAT INT LONG SHORT
            shl: INT LONG
            shr: INT LONG
            times: BYTE DOUBLE FLOAT INT LONG SHORT
            toByte: BYTE INT LONG SHORT
            toChar: INT
            toDouble: BYTE INT LONG SHORT
            toFloat: BYTE INT LONG SHORT
            toInt: BYTE INT LONG SHORT
            toLong: BYTE INT LONG SHORT
            toShort: BYTE INT LONG SHORT
            unaryMinus: BYTE INT LONG SHORT
            unaryPlus: BYTE INT LONG SHORT
            ushr: INT LONG
            xor: INT LONG
        """.trimIndent()
        assertEquals(expected, accepted.joinToString("\n"))
    }
}
