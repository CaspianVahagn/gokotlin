package gokotlin.frontend

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/**
 * P-193: the follow-up errors of a destructuring whose expression failed (`componentN()` of the error type, calls of its variables) are dropped by the bridge
 * from the FIR tree; the root error and every error that is not such a consequence stay.
 */
class DestructuringCascadeTest {
    @TempDir
    lateinit var dir: Path

    /** The errors of [body] (after a small prelude of declarations) as `line:col id 'name'` (the function of a `componentN` error), the line counted in [body]. */
    private fun errors(body: String): List<String> {
        val prelude = "class Ctx { fun err(): Any? = null }\nfun background() = Ctx()\nfun take(x: Int) = x\nclass P(val a: Int, val b: String) { operator fun component1() = a; operator fun component2() = b }\n"
        val f = dir.resolve("a.kt").also { it.writeText(prelude + body.trimIndent() + "\n") }
        val offset = prelude.lines().size - 1
        return FrontendBridge.analyze(listOf(f), FrontendOptions(root = dir)).diagnostics
            .filter { it.file == "a.kt" && it.severity == Severity.ERROR }
            .map { d ->
                val quoted = Regex("'([^']+)'").findAll(d.message).map { it.value }.toList()
                "${d.line - offset}:${d.col} ${d.id} " + ((if (d.id == "COMPONENT_FUNCTION_MISSING") quoted.lastOrNull() else quoted.firstOrNull()) ?: d.message)
            }
    }

    @Test
    fun `a declaration over an unresolved call keeps only the unresolved reference`() {
        val got = errors(
            """
            fun main() {
                val (ctx, cancel) = background().withCancel()
                defer { cancel() }
                println(ctx.err() == null)
                cancel()
                val later = { cancel(); ctx }
                later()
            }
            """,
        )
        assertEquals(listOf("2:38 UNRESOLVED_REFERENCE 'withCancel'"), got)
    }

    @Test
    fun `a call with the failed variable as receiver is dropped, also when componentN resolves`() {
        val got = errors("fun main() {\n    val (ctx, cancel) = background().withCancel()\n    println(ctx.err() == null)\n    println(cancel.nosuch)\n}")
        assertEquals(listOf("2:38 UNRESOLVED_REFERENCE 'withCancel'"), got)
    }

    @Test
    fun `a real List destructuring keeps an unresolved call on its variable`() {
        val got = errors("fun main() {\n    val (a, b) = listOf(1, 2)\n    a.nosuch()\n    println(b)\n}")
        assertEquals(listOf("3:7 UNRESOLVED_REFERENCE 'nosuch'"), got)
    }

    @Test
    fun `a receiver-less unresolved call keeps only the unresolved reference`() {
        assertEquals(listOf("2:25 UNRESOLVED_REFERENCE 'withCancel'"), errors("fun main() {\n    val (ctx, cancel) = withCancel(background())\n    cancel()\n}"))
    }

    @Test
    fun `a destructuring for loop over an unresolved call keeps only the unresolved reference (Q539)`() {
        val got = errors(
            """
            fun main() {
                for ((i, s) in listOf(1).nosuch()) {
                    println(i)
                    s()
                    do { val s = 1 } while (s() == Unit)
                }
                s()
            }
            """,
        )
        // after the loop `s` is not declared; the `do`/`while` condition sees the body's `s`, an `Int`, which the frontend reports as an unresolved reference too
        assertEquals(listOf("2:30 UNRESOLVED_REFERENCE 'nosuch'", "5:33 UNRESOLVED_REFERENCE 's'", "7:5 UNRESOLVED_REFERENCE 's'"), got)
    }

    @Test
    fun `braces in char literals and strings do not move the scope (Q540)`() {
        val got = errors(
            """
            fun f(ok: Boolean) {
                if (ok) {
                    val (ctx, cancel) = background().withCancel()
                    val c = '{'
                    println("{{ ${'$'}c")
                    cancel()
                }
                cancel()
                println("}")
                ctx.err()
            }
            """,
        )
        assertEquals(listOf("3:42 UNRESOLVED_REFERENCE 'withCancel'", "8:5 UNRESOLVED_REFERENCE 'cancel'", "10:5 UNRESOLVED_REFERENCE 'ctx'"), got)
    }

    @Test
    fun `a nested declaration of the same name shadows the variable`() {
        val got = errors(
            """
            fun main() {
                val (ctx, cancel) = background().withCancel()
                run {
                    val cancel = { println("inner") }
                    cancel()
                }
                run {
                    val cancel = nosuch()
                    cancel()
                }
                listOf(1).forEach { cancel -> cancel() }
                try { } catch (cancel: Exception) { cancel() }
                object { fun cancel(x: Int) = x; fun g() = cancel() }
                cancel()
            }
            """,
        )
        // the `cancel` of an unresolved `nosuch()` is not the destructuring's: its errors stay; so do the calls of an `Int` lambda parameter and of a `catch`
        // parameter (the frontend reports them as unresolved references) and of the object's member
        assertEquals(
            listOf(
                "2:38 UNRESOLVED_REFERENCE 'withCancel'", "7:5 CANNOT_INFER_PARAMETER_TYPE 'R'", "8:22 UNRESOLVED_REFERENCE 'nosuch'", "9:9 UNRESOLVED_REFERENCE 'cancel'",
                "11:35 UNRESOLVED_REFERENCE 'cancel'", "12:41 UNRESOLVED_REFERENCE 'cancel'", "13:48 NO_VALUE_FOR_PARAMETER 'x'",
            ),
            got,
        )
    }

    @Test
    fun `an unresolved reference of the same name elsewhere is reported`() {
        val got = errors(
            """
            fun f() {
                val (ctx, cancel) = background().withCancel()
                cancel()
            }
            fun g() {
                cancel()
                ctx.err()
            }
            """,
        )
        assertEquals(listOf("2:38 UNRESOLVED_REFERENCE 'withCancel'", "6:5 UNRESOLVED_REFERENCE 'cancel'", "7:5 UNRESOLVED_REFERENCE 'ctx'"), got)
    }

    @Test
    fun `componentN errors of a resolved expression stay`() {
        val got = errors(
            """
            fun main() {
                val (a, b) = take(nosuch())
                val (c, d) = 5
                val (x, y) = P(1, "s")
                println(x + y.length)
            }
            """,
        )
        assertEquals(
            listOf(
                "2:18 COMPONENT_FUNCTION_MISSING 'component1()'", "2:18 COMPONENT_FUNCTION_MISSING 'component2()'", "2:23 UNRESOLVED_REFERENCE 'nosuch'",
                "3:18 COMPONENT_FUNCTION_MISSING 'component1()'", "3:18 COMPONENT_FUNCTION_MISSING 'component2()'",
            ),
            got,
        )
    }
}
