package gokotlin.frontend

import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.math.BigInteger
import java.nio.file.Path
import kotlin.io.path.writeText

/** P-247: the KDoc of the user's declarations and the written form of integer constants, keyed by the IR that fir2ir made. */
class SourceFormsTest {
    @TempDir
    lateinit var dir: Path

    private fun analyze(text: String): FrontendResult.Success {
        val r = FrontendBridge.analyze(listOf(dir.resolve("c.kt").also { it.writeText(text) }), FrontendOptions(root = dir))
        assertTrue(r is FrontendResult.Success, (r as? FrontendResult.Failure)?.diagnostics?.joinToString("\n").orEmpty())
        return r as FrontendResult.Success
    }

    private fun IrFile.named(name: String) = declarations.first { (it as? IrDeclarationWithName)?.name?.asString() == name }

    @Test
    fun `KDoc of every declaration kind`() {
        val r = analyze(
            """
            /** Size of a kibibyte. */
            const val KIB = 1L shl 10

            /**
             * A point.
             *
             *   indented
             * @property x the x
             */
            class Point(
                val x: Int,
                /** The z. */
                val z: Int = 0,
            ) {
                /** Doubles x. */
                fun twice(): Int = x * 2

                /** The y. */
                val y: Int = 3

                /** From a pair. */
                constructor(a: Int, b: Int, c: Int) : this(a + b, c)
            }

            /** Colours. */
            enum class Color {
                /** Red one. */
                RED,
                GREEN,
            }

            /* not a KDoc */
            fun plain() {}

            /** Says hello. */
            @Suppress("unused")
            fun hello() {}
            """.trimIndent(),
        )
        val file = r.userFiles.single()
        val forms = r.sourceForms
        assertEquals(listOf("Size of a kibibyte."), forms.doc(file.named("KIB")))
        val point = file.named("Point") as IrClass
        assertEquals(listOf("A point.", "", "  indented", "@property x the x"), forms.doc(point))
        assertEquals(listOf("Doubles x."), forms.doc(point.declarations.filterIsInstance<IrSimpleFunction>().first { it.name.asString() == "twice" }))
        assertEquals(listOf("The y."), forms.doc(point.declarations.filterIsInstance<IrProperty>().first { it.name.asString() == "y" }))
        // a property of the primary constructor: the KDoc on its parameter
        assertEquals(listOf("The z."), forms.doc(point.declarations.filterIsInstance<IrProperty>().first { it.name.asString() == "z" }))
        assertEquals(emptyList<String>(), forms.doc(point.declarations.filterIsInstance<IrProperty>().first { it.name.asString() == "x" }))
        val ctors = point.declarations.filterIsInstance<IrConstructor>()
        assertEquals(listOf("From a pair."), forms.doc(ctors.first { !it.isPrimary }))
        assertEquals(emptyList<String>(), forms.doc(ctors.first { it.isPrimary }))
        val color = file.named("Color") as IrClass
        assertEquals(listOf("Colours."), forms.doc(color))
        val entries = color.declarations.filterIsInstance<IrEnumEntry>()
        assertEquals(listOf("Red one."), forms.doc(entries.first { it.name.asString() == "RED" }))
        assertEquals(emptyList<String>(), forms.doc(entries.first { it.name.asString() == "GREEN" }))
        assertEquals(emptyList<String>(), forms.doc(file.named("plain")))
        assertEquals(listOf("Says hello."), forms.doc(file.named("hello")))
        // what the data class / class machinery generates has no KDoc of its own
        assertTrue(point.declarations.filterIsInstance<IrSimpleFunction>().filter { it.name.asString() != "twice" }.all { forms.doc(it).isEmpty() })
    }

    @Test
    fun `integer constants as written`() {
        val r = analyze(
            """
            const val KIB = 1L shl 10
            const val MIB = KIB shl 10
            const val MASK = 0x7F
            const val BITS = 0b1010
            const val MILLION = 1_000_000
            const val TWO_U = 1__0
            const val NEG = -0x10
            const val SUM = (1 + 2) * 3
            const val INV = 5.inv()
            const val S = "text"
            const val D = 1.5
            const val U = 3u
            const val CONV = 7.toLong()
            """.trimIndent(),
        )
        val file = r.userFiles.single()
        fun form(n: String) = r.sourceForms.constForm(file.named(n) as IrProperty)
        fun lit(t: String, v: Long) = ConstForm.Literal(t, BigInteger.valueOf(v))
        assertEquals(ConstForm.Binary("<<", lit("1", 1), lit("10", 10)), form("KIB"))
        assertEquals(ConstForm.Binary("<<", ConstForm.Ref(file.named("KIB") as IrProperty), lit("10", 10)), form("MIB"))
        assertEquals(lit("0x7F", 127), form("MASK"))
        assertEquals(lit("0b1010", 10), form("BITS"))
        assertEquals(lit("1_000_000", 1000000), form("MILLION"))
        assertEquals(lit("1_0", 10), form("TWO_U"))
        assertEquals(ConstForm.Unary("-", lit("0x10", 16)), form("NEG"))
        assertEquals(ConstForm.Binary("*", ConstForm.Binary("+", lit("1", 1), lit("2", 2)), lit("3", 3)), form("SUM"))
        assertEquals(ConstForm.Unary("^", lit("5", 5)), form("INV"))
        assertNull(form("S"))
        assertNull(form("D"))
        assertNull(form("U"))
        assertNull(form("CONV"))
    }

    @Test
    fun `Go reading of an integer literal`() {
        assertEquals("1_000", SourceFormsCollector.goLiteral("1__000L"))
        assertEquals(null, SourceFormsCollector.goLiteral("3u"))
        assertEquals(BigInteger.valueOf(255), SourceFormsCollector.goValue("0xFF"))
        assertEquals(BigInteger.valueOf(10), SourceFormsCollector.goValue("0b1_010"))
        // Go reads a leading 0 as octal: never printed where Kotlin means decimal
        assertEquals(BigInteger.valueOf(8), SourceFormsCollector.goValue("010"))
        assertEquals(null, SourceFormsCollector.goValue("1_"))
        assertEquals(listOf("A.", "", "B."), SourceFormsCollector.kdocLines("/** A.\n *\n * B.\n */"))
        assertEquals(listOf("One line."), SourceFormsCollector.kdocLines("/** One line. */"))
    }

    @Test
    fun `comments of function bodies by statement`() {
        // P-547: the lines count from 1
        val text = """
            // of the file
            fun f(n: Int): Int { // f starts
                // one
                // two
                val a = n + 1 // trailing
                /*
                 * block
                 * text
                 */
                val b = listOf(1,
                    // in an expression
                    2)
                when (a) {
                    // branch
                    1 -> println(1)
                    else -> println(2) // last
                }
                return a + b.size
                // end
            }
            class C {
                // member
                val x = 1
                init {
                    // init
                    println(x)
                }
            }
        """.trimIndent()
        val r = analyze(text)
        val comments = r.sourceForms.comments(r.userFiles.single().fileEntry.name)
        val lines = text.lines()
        assertEquals(
            listOf(
                "f starts" to "val a = n + 1 // trailing", "one" to "val a = n + 1 // trailing", "two" to "val a = n + 1 // trailing", "trailing" to "val a = n + 1 // trailing",
                "block/text" to "val b = listOf(1,", "branch" to "1 -> println(1)", "last" to "else -> println(2) // last", "init" to "println(x)",
            ),
            comments.map { it.text.joinToString("/") to lines[it.target.first - 1].trim() },
        )
        assertEquals(setOf(1..20 /* with the comment above it */, 21..28), comments.map { it.owner }.toSet())
    }
}
