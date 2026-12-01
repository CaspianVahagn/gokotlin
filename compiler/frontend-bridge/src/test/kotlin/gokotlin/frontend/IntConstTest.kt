package gokotlin.frontend

import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/** S0-09a/b: 64-bit `Int` constants (D1) and the guard for what the evaluator cannot re-evaluate. Row numbers: docs/research/s0-09-int-folding.md. */
class IntConstTest {
    @TempDir
    lateinit var dir: Path

    private fun analyze(text: String): FrontendResult =
        FrontendBridge.analyze(listOf(dir.resolve("c.kt").also { it.writeText(text) }), FrontendOptions(root = dir))

    private fun consts(text: String): Map<String, Any?> {
        val r = analyze(text)
        assertTrue(r is FrontendResult.Success, (r as? FrontendResult.Failure)?.diagnostics?.joinToString("\n").orEmpty())
        val file: IrFile = (r as FrontendResult.Success).userFiles.single()
        return file.declarations.filterIsInstance<IrProperty>().filter { it.isConst }
            .associate { it.name.asString() to (it.backingField?.initializer?.expression as IrConst).value }
    }

    @Test
    fun `rows 1 2 4 5 7 16 18 are evaluated with 64-bit Int`() {
        val c = consts(
            """
            const val K = 2147483647 + 1
            const val K2 = K + 1
            const val SH = 1 shl 40
            const val SH31 = 1 shl 31
            const val MUL = 100000 * 100000
            const val LI = 3000000000L.toInt()
            const val S = "v=${'$'}K"
            """.trimIndent(),
        )
        assertEquals(2147483648L, c["K"])
        assertEquals(2147483649L, c["K2"])
        assertEquals(1099511627776L, c["SH"])
        assertEquals(2147483648L, c["SH31"])
        assertEquals(10000000000L, c["MUL"])
        assertEquals(3000000000L, c["LI"])
        assertEquals("v=2147483648", c["S"])
    }

    @Test
    fun `operators wrap at 64 bit and in-range constants keep their kind`() {
        val c = consts(
            """
            const val A = 9223372036854775807L.toInt() + 1
            const val B = -1 ushr 1
            const val C = 7 / 2 + 7 % 4 + (5 and 3) + (5 or 3) + (5 xor 3) + 1.inv()
            const val D: Long = 3_000_000_000 * 4
            const val E = 2 + 3
            const val G = 1.5 * 2
            """.trimIndent(),
        )
        assertEquals(Long.MIN_VALUE, c["A"])
        assertEquals(Long.MAX_VALUE, c["B"])
        assertEquals(3L + 3 + 1 + 7 + 6 + -2, (c["C"] as Number).toLong())
        assertEquals(12000000000L, c["D"])
        assertEquals(5, c["E"]) // unchanged: still an Int-kind constant
        assertEquals(3.0, c["G"])
    }

    @Test
    fun `non-const expressions are untouched`() {
        val r = analyze("val a = 2147483647 + 1\nfun main() { println(1 shl 40) }\n")
        assertTrue(r is FrontendResult.Success)
    }

    // Each research row wrapped with `1.5.toInt()`, which the evaluator does not know (Double): the guard must report it.
    private fun guard(decls: String, line: Int, col: Int) {
        val r = analyze(decls)
        r as FrontendResult.Failure
        val d = r.errors.single { it.id == "INT_CONST_64BIT" }
        assertEquals("c.kt", d.file)
        assertEquals(line, d.line)
        assertEquals(col, d.col)
        assertTrue(d.render().startsWith("c.kt:$line:$col: error: "), d.render())
    }

    @Test
    fun `fallback guard reports rows 1 4 5 7 16 18 with a source position`() {
        guard("const val K = 2147483647 + 1 + 1.5.toInt()\n", 1, 15)
        guard("const val SH = (1 shl 40) + 1.5.toInt()\n", 1, 16)
        guard("const val SH31 = (1 shl 31) + 1.5.toInt()\n", 1, 18)
        guard("const val MUL = 100000 * 100000 + 1.5.toInt()\n", 1, 17)
        guard("const val LI = 3000000000L.toInt() + 1.5.toInt()\n", 1, 16)
        guard("const val K = 1\nconst val S = \"v=\${K + 1.5.toInt()}\"\n", 2, 20)
    }

    @Test
    fun `guard ignores constants without Int calls`() {
        val c = consts("const val X = 1.5 * 2\nconst val S = \"a\" + \"b\"\nconst val B = true && false\nconst val L = 5L\n")
        assertEquals(3.0, c["X"])
        assertEquals("ab", c["S"])
    }
}
