package gokotlin.frontend

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** P-441: a declaration of a Go binding stub that Kotlin rejects is left out of the analysis, with a warning, instead of failing every program that imports its package. */
class StubRepairTest {
    @TempDir
    lateinit var dir: Path

    private val head = "@file:Suppress(\"WRONG_MODIFIER_TARGET\", \"NON_ABSTRACT_FUNCTION_WITH_NO_BODY\", \"MUST_BE_INITIALIZED_OR_BE_ABSTRACT\", \"NOTHING_TO_INLINE\")\n"

    private fun analyze(stub: String, main: String, stubName: String = "p.kt"): FrontendResult {
        val s = dir.resolve(stubName).also { it.writeText(head + stub.trimIndent() + "\n") }
        val m = dir.resolve("main.kt").also { it.writeText(main.trimIndent() + "\n") }
        return FrontendBridge.analyze(listOf(m), FrontendOptions(root = dir, stubSources = listOf(s))).also { assertEquals(head + stub.trimIndent() + "\n", s.readText(), "the file on disk is not touched") }
    }

    private fun lines(r: FrontendResult) = r.diagnostics.filter { it.file?.startsWith("<stdlib>/") != true }.map { "${it.file}:${it.line}:${it.col} ${it.severity} ${it.message.substringBefore(" (the stub generator")}" }

    private val stub = """
        package go.p

        /** Fine. */
        @gokotlin.GoName(name = "Ok", pkg = "p", results = 1)
        public external fun ok(): Int

        /** A type parameter that nobody declares. */
        @gokotlin.GoName(name = "N", pkg = "p", results = 1)
        public external fun n(n: Int_): Int_

        @gokotlin.GoName(name = "Rand", pkg = "p")
        public external class Rand {
            @gokotlin.GoName(recv = "zero")
            public constructor()

            @gokotlin.GoName(name = "N", recv = "pointer", results = 1)
            public fun n(n: Int_): Int_

            @gokotlin.GoName(name = "One", recv = "pointer", results = 1)
            public fun one(): Int
        }
    """

    @Test
    fun `a broken function and a broken member are left out and the rest of the package is there`() {
        val r = analyze(stub, "import go.p.*\n\nfun main() { println(ok() + Rand().one()) }")
        assertTrue(r is FrontendResult.Success, r.diagnostics.toString())
        assertEquals(
            listOf("p.kt:8:1 WARNING gokt-bind: left out: n: Unresolved reference 'Int_'.", "p.kt:17:5 WARNING gokt-bind: left out: n: Unresolved reference 'Int_'."),
            lines(r),
        )
    }

    @Test
    fun `a program that uses what was left out gets the error at its own line, with the reason above`() {
        val r = analyze(stub, "import go.p.*\n\nfun main() { println(Rand().n(1)) }")
        assertTrue(r is FrontendResult.Failure)
        assertEquals("main.kt:3:29 ERROR Unresolved reference 'n' on receiver of type 'Rand'.", lines(r).last())
        assertEquals(3, lines(r).size)
    }

    @Test
    fun `what needs a left-out declaration goes in the next round`() {
        val r = analyze(
            """
            package go.p

            public external class Bad : Missing {
                public fun f(): Int
            }

            public inline fun Bad.twice(): Int = this.f() * 2

            public inline fun four(): Int = twiceTwo()

            public inline fun twiceTwo(): Int = nothing()

            public external fun ok(): Int
            """,
            "import go.p.ok\n\nfun main() { println(ok()) }",
        )
        assertTrue(r is FrontendResult.Success, r.diagnostics.toString())
        assertEquals(listOf("Bad: Unresolved reference 'Missing'.", "twice: Unresolved reference 'Bad'.", "four: Unresolved reference 'twiceTwo'.", "twiceTwo: Unresolved reference 'nothing'."), lines(r).map { it.substringAfter("left out: ") })
    }

    @Test
    fun `errors of the program and of a hand-written extension source are reported as they are`() {
        val r = analyze(stub, "import go.p.*\n\nfun main() { println(nosuch()) }")
        assertEquals("main.kt:3:22 ERROR Unresolved reference 'nosuch'.", lines(r).last())
        val ext = analyze("package gokotlin.ext\n\npublic fun f(): Int = nosuch()", "fun main() {}", "ext.kt")
        assertEquals(listOf("ext.kt:4:23 ERROR Unresolved reference 'nosuch'."), lines(ext))
    }
}
