package gokotlin.frontend

import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.writeText

/**
 * P-198b (ADR-0045, amendment "Amended for P-198"): the library header that the frontend drafts from FIR and finishes with the IR of fir2ir. The goldens `header_library` and
 * `header_cuts` check whole headers with the Go names of the backend; this test checks the frontend's part with a name function of its own.
 */
class LibraryHeaderTest {
    @TempDir
    lateinit var dir: Path

    private fun analyze(text: String, header: Boolean = true): FrontendResult {
        val lib = dir.resolve("lib/Lib.kt").also { Files.createDirectories(it.parent); it.writeText(text) }
        return FrontendBridge.analyze(listOf(lib), FrontendOptions(root = dir, headerSources = if (header) listOf(lib) else emptyList()))
    }

    private fun header(text: String): String {
        val r = analyze(text)
        assertTrue(r is FrontendResult.Success, (r as? FrontendResult.Failure)?.diagnostics?.joinToString("\n") { it.render() }.orEmpty())
        val files = (r as FrontendResult.Success).header!!.files
        assertEquals(1, files.size)
        return files.single().text(::names)
    }

    /** A stand-in for the backend's Go names: the Kotlin name of the declaration. */
    private fun names(d: IrDeclaration): List<String> = listOf("k=" + ((d as? IrDeclarationWithName)?.name?.asString() ?: "?"))

    private fun body(header: String) = header.lines().dropWhile { !it.startsWith("package ") }.drop(1).joinToString("\n").trim()

    @Test
    fun `defaults keep what they name, unused private declarations go, bodies go, internal stays`() {
        val h = header(
            """
            package lib

            fun greet(name: String, greeting: String = word + mark()) = "${'$'}greeting ${'$'}name"
            private val word = "hello"
            private fun mark() = "!"
            private fun unused() = 1
            internal fun secret(): Int {
                return 7
            }
            inline fun twice(f: () -> Int) = f() + f()
            """.trimIndent(),
        )
        assertEquals(
            """
            @gokotlin.internal.GoHeaderNames("k=greet") fun greet(name: String, greeting: String = word + mark()): kotlin.String
            @gokotlin.internal.GoHeaderNames("k=word") private val word: kotlin.String
            @gokotlin.internal.GoHeaderNames("k=mark") private fun mark(): kotlin.String
            @gokotlin.internal.GoHeaderNames("k=secret") internal fun secret(): Int
            @gokotlin.internal.GoHeaderNames("k=twice") inline fun twice(f: () -> Int) = f() + f()
            """.trimIndent(),
            body(h),
        )
        assertTrue(h.startsWith("// gokotlin library header of Lib.kt"), h)
        assertTrue("@file:gokotlin.internal.GoHeader\n" in h, h)
    }

    @Test
    fun `sealed subclasses stay whatever their visibility, a non-abstract interface member keeps a body`() {
        val h = body(
            header(
                """
                package lib

                sealed interface R {
                    fun d(): String = "r"
                }
                class Ok : R
                private object No : R
                """.trimIndent(),
            ),
        )
        assertTrue("fun d(): String { kotlin.TODO() }" in h, h)
        assertTrue("private object No : R" in h, h)
        assertTrue("class Ok : R" in h, h)
    }

    @Test
    fun `an accessor property stays one and a getter-only body becomes a stub`() {
        val h = body(
            header(
                """
                package lib

                class C {
                    val a = 1
                    val b get() = a + 1
                }
                """.trimIndent(),
            ),
        )
        assertTrue("val a: kotlin.Int\n" in h, h)
        assertTrue("val b: kotlin.Int get() = kotlin.TODO()" in h, h)
    }

    @Test
    fun `a type the source cannot spell is an error at the declaration`() {
        val r = analyze(
            """
            package lib

            private val o = object {
                val x = 1
            }
            fun f(n: Int = o.x) = n
            """.trimIndent(),
        )
        assertTrue(r is FrontendResult.Failure, r.toString())
        val d = (r as FrontendResult.Failure).diagnostics.single { it.id == "LIBRARY_HEADER" }
        assertTrue("write its type" in d.message, d.message)
        assertEquals(3, d.line)
    }

    /** The header analysed as a consumer sees it: as stub sources next to a program [use]; the errors, rendered. */
    private fun consumerErrors(header: String, use: String): List<String> {
        val h = dir.resolve("h/Lib.kt").also { Files.createDirectories(it.parent); it.writeText(header) }
        val app = dir.resolve("app/App.kt").also { Files.createDirectories(it.parent); it.writeText(use) }
        val r = FrontendBridge.analyze(listOf(app), FrontendOptions(root = dir, stubSources = listOf(h)))
        return r.diagnostics.filter { it.severity == Severity.ERROR }.map { it.render() }
    }

    @Test
    fun `an import of a private declaration that the header drops goes with it`() {
        val h = header(
            """
            package lib

            import lib.hidden

            private fun hidden() = 1
            fun shown() = 2
            """.trimIndent(),
        )
        assertFalse("hidden" in h, h)
        assertEquals(emptyList<String>(), consumerErrors(h, "package app\n\nimport lib.shown\n\nfun main() {\n    println(shown())\n}\n"))
    }

    @Test
    fun `no header without a request, and the same text every time`() {
        val text = "package lib\n\nfun a(x: Int = 1) = x\nclass B(val n: Int)\n"
        val plain = analyze(text, header = false)
        assertTrue(plain is FrontendResult.Success)
        assertNull((plain as FrontendResult.Success).header)
        assertEquals(header(text), header(text))
        assertFalse("kotlin.TODO" in header(text))
    }
}
