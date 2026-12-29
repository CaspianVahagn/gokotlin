package gokotlin.frontend

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.symbols.impl.IrFunctionFakeOverrideSymbol
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/** P-819: Kotlin's checkers of the kind `Platform` run before fir2ir. The messages are in the goldens `local_class_checks*`, `enum_entry_missing_member` and `inline_less_visible_type`. */
class PlatformCheckersTest {
    @TempDir
    lateinit var dir: Path

    private val stub = """
        package go.example.com.lib

        @gokotlin.GoName(name = "Source", pkg = "example.com/lib")
        public external interface Source {
            @gokotlin.GoName(name = "Exp", recv = "interface", error = true, results = 1, nonNull = "0")
            public fun exp(): Item

            @gokotlin.GoName(name = "Name", recv = "interface", results = 1)
            public fun name(): String
        }

        @gokotlin.GoName(name = "Item", pkg = "example.com/lib")
        public external class Item
    """.trimIndent() + "\n"

    private fun analyse(code: String): FrontendResult {
        val stubPath = dir.resolve("lib.kt").also { it.writeText(stub) }
        val file = dir.resolve("a.kt").also { it.writeText("import go.example.com.lib.*\n$code\n") }
        return FrontendBridge.analyze(listOf(file), FrontendOptions(root = dir, stubSources = listOf(stubPath)))
    }

    private fun found(code: String): List<String> = analyse(code).diagnostics.map { "${it.line - 1}:${it.col} ${it.id}" }

    /** What the checkers report about JavaScript for a class that implements a Go interface must not reach fir2ir: with an error it leaves such calls unlinked (P-155). */
    @Test
    fun `calls of inherited members stay linked in a class that implements a Go interface`() {
        val result = analyse(
            """
            class Bytes(val xs: List<Byte>) : Source {
                override fun exp(): Item? = null
                override fun name(): String = xs.size.toString() + xs.isEmpty()
            }
            fun make(xs: ArrayDeque<Byte>): Source = object : Source {
                override fun exp(): Item? = null
                override fun name(): String = xs.size.toString() + xs.isEmpty()
            }
            """.trimIndent(),
        )
        var calls = 0
        val unlinked = ArrayList<String>()
        for (file in (result as FrontendResult.Success).userFiles) file.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitCall(expression: IrCall) {
                calls++
                if (expression.symbol is IrFunctionFakeOverrideSymbol || !expression.symbol.isBound) unlinked += expression.symbol.toString()
                expression.acceptChildrenVoid(this)
            }
        })
        assertTrue(calls >= 8, "$calls calls")
        assertEquals(emptyList<String>(), unlinked)
        assertEquals(emptyList<String>(), result.diagnostics.map { it.toString() })
    }

    @Test
    fun `a wrong result in an object that implements a Go interface is still an error`() {
        assertEquals(listOf("1:58 RETURN_TYPE_MISMATCH_ON_OVERRIDE"), found("fun f(): Source = object : Source { override fun name(): String? = null; override fun exp() = Item() }"))
        assertEquals(listOf("1:19 ABSTRACT_MEMBER_NOT_IMPLEMENTED"), found("fun f(): Source = object : Source { override fun exp(): Item? = null }"))
    }

    @Test
    fun `Suppress works in a body as for a class of the file`() {
        assertEquals(listOf("1:32 EXTENSION_SHADOWED_BY_MEMBER"), found("fun f() { class C { val String.length: Int get() = 1 }; println(C()) }"))
        assertEquals(emptyList<String>(), found("@Suppress(\"EXTENSION_SHADOWED_BY_MEMBER\") fun f() { class C { val String.length: Int get() = 1 }; println(C()) }"))
    }
}
