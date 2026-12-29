package gokotlin.frontend

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrCallableReference
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrPropertyReference
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrRichFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrRichPropertyReference
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/** P-514: the IR of callable references ([PlainReferences]) and of smart-cast receivers ([SmartCastReceivers]) that the backend reads is the one of Kotlin 2.4. */
class PlainReferencesTest {
    @TempDir
    lateinit var dir: Path

    private val prelude = "class P(val a: Int) { var w = 1; fun m(x: Int) = a + x; fun <T> g(x: T) = x }\nfun top(x: Int, y: Int = 2) = x + y\nfun <T> show(x: T) = x.toString()\nfun Any?.ext() = this == null\n" +
        "const val MAX = 5\nfun interface F { fun f(x: Int): Int }\nfun takeUnit(f: (Int) -> Unit) = f(1)\nfun take1(f: (Int) -> Int) = f(1)\n"

    private fun nodes(body: String): List<IrElement> {
        val f = dir.resolve("a.kt").also { it.writeText(prelude + body + "\n") }
        val r = FrontendBridge.analyze(listOf(f), FrontendOptions(root = dir))
        assertTrue(r is FrontendResult.Success, r.diagnostics.joinToString("\n") { it.render() })
        val out = ArrayList<IrElement>()
        (r as FrontendResult.Success).userFiles.single().acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { out += element; element.acceptChildrenVoid(this) }
        })
        return out
    }

    /** The references of [body]: kind, target, how many arguments are bound, the type arguments, the origin. */
    private fun references(body: String): List<String> = nodes(body).also { all ->
        assertTrue(all.none { it is IrRichFunctionReference || it is IrRichPropertyReference }, "a rich reference is left")
    }.filterIsInstance<IrCallableReference<*>>().map { r ->
        val kind = when (r) { is IrFunctionReference -> "fun"; is IrPropertyReference -> "prop"; else -> "local" }
        val types = r.typeArguments.map { it?.render()?.removePrefix("kotlin.") }
        listOfNotNull(kind, (r.symbol.owner as IrDeclarationWithName).name.asString(), "bound ${r.arguments.count { it != null }}", types.takeIf { it.isNotEmpty() }?.toString(), r.origin?.debugName?.lowercase()).joinToString(" ")
    }

    @Test
    fun `functions, bound and not, with their type arguments`() {
        assertEquals(listOf("fun top bound 0"), references("val r: (Int, Int) -> Int = ::top"))
        assertEquals(listOf("fun show bound 0 [Int]"), references("val r: (Int) -> String = ::show"))
        assertEquals(listOf("fun m bound 0"), references("val r = P::m"))
        assertEquals(listOf("fun m bound 1"), references("val r = P(1)::m"))
        assertEquals(listOf("fun g bound 1 [String]"), references("val r: (String) -> String = P(1)::g"))
        assertEquals(listOf("fun ext bound 1"), references("val r = 5::ext"))
        assertEquals(listOf("fun <init> bound 0"), references("val r = ::P"))
    }

    @Test
    fun `properties, a const val too`() {
        assertEquals(listOf("prop a bound 0", "prop w bound 1", "prop MAX bound 0"), references("val r = P::a\nval s = P(1)::w\nval t = ::MAX"))
    }

    @Test
    fun `an adapted reference is a block of the adapter and a reference to it`() {
        val body = "fun main() { take1(::top); takeUnit(P(1)::m) }"
        val got = references(body)
        assertEquals(listOf("bound 0 adapted_function_reference", "bound 1 adapted_function_reference"), got.map { it.split(" ").drop(2).joinToString(" ") })
        assertEquals(2, nodes(body).count { it is IrBlock && it.statements.lastOrNull() is IrFunctionReference })
    }

    @Test
    fun `what fir2ir makes for a reference has its offsets`() {
        assertTrue(nodes("fun main() { take1(::top); takeUnit(P(1)::m) }").filterIsInstance<IrReturn>().none { it.startOffset < 0 })
    }

    @Test
    fun `a receiver that is known not to be null has a cast, one that is known to be null too`() {
        fun casts(body: String) = nodes(body).filterIsInstance<IrTypeOperatorCall>().filter { it.operator == IrTypeOperator.IMPLICIT_CAST && it.argument is IrGetValue }.map { it.type.render() }
        fun members(body: String) = nodes(body).filterIsInstance<IrTypeOperatorCall>().filter { it.operator == IrTypeOperator.IMPLICIT_CAST }.map { it.type.render() }
        assertEquals(listOf("kotlin.Int"), casts("fun f(x: Int?) = if (x != null) x.ext() else false"))
        assertEquals(listOf("{T of <root>.f & Any}"), casts("fun <T> f(x: T) = if (x != null) x.ext() else false"))
        assertEquals(listOf("kotlin.Nothing?"), casts("fun f(x: Int?) = if (x == null) x.ext() else false"))
        // a member of the implicit `this`: the two have one range
        assertEquals(listOf("kotlin.Nothing?"), members("class B(val v: Int?) { fun f() = if (v == null) v.ext() else false }"))
        assertEquals(listOf("<root>.B", "kotlin.Nothing?"), members("class B(val v: Int?)\nfun B?.f() = if (this != null && v == null) v.ext() else false").distinct().sorted())
        assertEquals(emptyList<String>(), casts("fun f(x: Int?, y: Int) = x.ext() || y.ext()"))
    }
}
