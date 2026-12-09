package gokotlin.driver

import gokotlin.backend.lower.FusionGate
import gokotlin.frontend.FrontendBridge
import gokotlin.frontend.FrontendOptions
import gokotlin.frontend.FrontendResult
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-142: the effect gate of the collection chain fusion ([FusionGate]) on the IR of real lambdas (before any lowering), one function per construct of the
 * ticket's scope: `ok_*` must pass, `no_*` must be refused. Plus the Go of a fused and an unfused chain through the whole compiler.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CollectionChainFusionTest {
    private val repo: Path = Path.of("../..").toAbsolutePath().normalize() // test working dir is compiler/driver
    private val bindings = GoBindings(repo.resolve("bind"), repo.resolve("build/test-bindings"))

    private val source = """
        import go.image.Point
        import go.strings.hasPrefix

        class Book(val title: String, val pages: Int, var count: Int, val subtitle: String?, val any: Any, val tags: List<String>, val price: Double, val owner: Owner, val at: Point) {
            val big: Boolean get() = pages > 300
            lateinit var late: String
        }
        class Owner(val name: String) {
            override fun equals(other: Any?): Boolean = other is Owner && other.name == name
            override fun hashCode(): Int = name.hashCode()
        }
        open class Base(open val size: Int)
        data class Pt(val x: Int, val y: Int)
        object Config { val limit = 3 }
        enum class Level { LOW, HIGH }
        fun check(b: Book): Boolean = b.pages > 0
        fun five(): Int = 5

        fun ok_localRead(xs: List<Book>): List<Book> { val k = 3; return xs.filter { it.pages > k } }
        fun ok_paramRead(xs: List<Book>, k: Int): List<Book> = xs.filter { it.pages > k }
        fun ok_varRead(xs: List<Book>): List<Book> { var k = 3; k++; return xs.filter { it.pages > k } }
        fun ok_valProperty(xs: List<Book>): List<Book> = xs.filter { it.pages > 0 }
        fun ok_varProperty(xs: List<Book>): List<Book> = xs.filter { it.count > 0 }
        fun ok_goStructField(xs: List<Book>): List<Book> = xs.filter { it.at.x > 0 }
        fun ok_arithmetic(xs: List<Book>): List<Book> = xs.filter { it.pages * 2 + 1 - 3 > -it.pages }
        fun ok_divisionByConstant(xs: List<Book>): List<Book> = xs.filter { it.pages / 2 > 0 && it.pages % 3 == 0 }
        fun ok_floatingDivision(xs: List<Book>, w: Double): List<Book> = xs.filter { it.price / w > 1.0 }
        fun ok_logic(xs: List<Book>): List<Book> = xs.filter { it.pages > 1 && !(it.pages < 0) || it.pages >= 7 }
        fun ok_equalsPrimitiveString(xs: List<Book>): List<Book> = xs.filter { it.title == "Go" && it.pages == 3 && it.price != 1.5 }
        fun ok_template(xs: List<Book>): List<Book> = xs.filter { "${'$'}{it.title}:${'$'}{it.pages}".length > 3 }
        fun ok_stringPlus(xs: List<Book>): List<Book> = xs.filter { (it.title + "x" + it.pages).isNotEmpty() }
        fun ok_ifWhen(xs: List<Book>): List<Book> = xs.filter { if (it.pages > 3) true else when (it.title) { "a" -> true; else -> false } }
        fun ok_whitelist(xs: List<Book>): List<Book> = xs.filter { it.title.startsWith("K") || it.title.uppercase().isEmpty() || it.tags.size > 0 || "x" in it.tags }
        fun ok_dataClassEquals(xs: List<Book>, p: Pt): List<Book> = xs.filter { Pt(it.pages, 1) == p }
        fun ok_dataClassComponents(xs: List<Pt>): List<Pt> = xs.filter { (a, b) -> a > b }
        fun ok_safeCallElvis(xs: List<Book>): List<Book> = xs.filter { (it.subtitle?.length ?: 0) > 2 }
        fun ok_safeCastIs(xs: List<Book>): List<Book> = xs.filter { (it.any as? String) != null || it.any is Int }
        fun ok_localVals(xs: List<Book>): List<Book> = xs.filter { val p = it.pages; val q = p * 2; q > 3 }
        fun ok_nullCheckOfAnyClass(xs: List<Book>): List<Book> = xs.filter { it.subtitle != null }
        fun ok_intByDouble(xs: List<Book>): List<Book> = xs.filter { it.pages / 2.0 > 1.0 }
        fun ok_enumAndConstants(xs: List<Book>): List<Book> = xs.filter { Level.LOW.ordinal < it.pages && 'a' < 'b' }
        fun ok_emptyUnitLambda(xs: List<Book>): List<Book> = xs.onEach { }
        fun no_printingUnitLambda(xs: List<Book>): List<Book> = xs.onEach { println(it) }

        fun no_userCall(xs: List<Book>): List<Book> = xs.filter { check(it) }
        fun no_stdlibNotListed(xs: List<Book>): List<Book> = xs.filter { it.title.substring(1).isEmpty() }
        fun no_goCall(xs: List<Book>): List<Book> = xs.filter { hasPrefix(it.title, "K") }
        fun no_notNullAssertion(xs: List<Book>): List<Book> = xs.filter { it.subtitle!!.isEmpty() }
        fun no_cast(xs: List<Book>): List<Book> = xs.filter { (it.any as String).isEmpty() }
        fun no_indexing(xs: List<Book>): List<Book> = xs.filter { it.tags[0] == "x" }
        fun no_stringIndexing(xs: List<Book>): List<Book> = xs.filter { it.title[0] == 'K' }
        fun no_divisionByVariable(xs: List<Book>, k: Int): List<Book> = xs.filter { it.pages / k > 0 }
        fun no_remainderByZero(xs: List<Book>): List<Book> = xs.filter { it.pages % 0 > 0 }
        fun no_throw(xs: List<Book>): List<Book> = xs.filter { if (it.pages < 0) throw IllegalStateException("x") else true }
        fun no_assignment(xs: List<Book>): List<Book> { var n = 0; return xs.filter { n++ > 0 } }
        fun no_labelledReturn(xs: List<Book>): List<Book> = xs.filter { if (it.pages > 3) return@filter true; false }
        fun no_nonLocalReturn(xs: List<Book>): List<Book> { xs.filter { if (it.pages < 0) return emptyList(); true }; return xs }
        fun no_twoStatements(xs: List<Book>): List<Book> = xs.filter { it.pages; true }
        fun no_localVar(xs: List<Book>): List<Book> = xs.filter { var t = it.pages; t > 0 }
        fun no_objectRead(xs: List<Book>): List<Book> = xs.filter { it.pages > Config.limit }
        fun no_customGetter(xs: List<Book>): List<Book> = xs.filter { it.big }
        fun no_lateinit(xs: List<Book>): List<Book> = xs.filter { it.late.isEmpty() }
        fun no_openProperty(xs: List<Base>): List<Base> = xs.filter { it.size > 0 }
        fun no_userEquals(xs: List<Book>, o: Owner): List<Book> = xs.filter { it.owner == o }
        fun no_templateOfClass(xs: List<Book>): List<Book> = xs.filter { "${'$'}{it.owner}".isEmpty() }
        fun no_nestedLambda(xs: List<Book>): List<Book> = xs.filter { it.tags.any { t -> t.isEmpty() } }
        fun no_containsWithUserEquals(xs: List<Book>, os: List<Owner>): List<Book> = xs.filter { it.owner in os }

        fun ok_takeArgument(xs: List<Book>, k: Int): List<Book> = xs.take(k + 1)
        fun no_takeArgument(xs: List<Book>): List<Book> = xs.take(five())
    """.trimIndent() + "\n"

    private val lambdas = LinkedHashMap<String, IrFunctionExpression>()
    private val takeArgs = LinkedHashMap<String, IrExpression>()

    @BeforeAll
    fun analyze(@TempDir dir: Path) {
        val src = dir.resolve("gate.kt")
        Files.writeString(src, source)
        val fe = FrontendBridge.analyze(listOf(src), FrontendOptions(root = repo, stubSources = bindings.stubsFor("fusion_gate", listOf(src))))
        assertTrue(fe is FrontendResult.Success, fe.toString())
        for (file in (fe as FrontendResult.Success).userFiles) for (fn in file.declarations.filterIsInstance<IrSimpleFunction>()) {
            val name = fn.name.asString()
            if (!name.startsWith("ok_") && !name.startsWith("no_")) continue
            fn.body!!.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitCall(expression: IrCall) {
                    when (expression.symbol.owner.name.asString()) {
                        "filter", "onEach" -> (expression.arguments.last() as? IrFunctionExpression)?.let { lambdas.putIfAbsent(name, it) }
                        "take" -> expression.arguments.last()?.let { takeArgs.putIfAbsent(name, it) }
                    }
                    super.visitCall(expression)
                }
            }, null)
        }
    }

    @Test
    fun `every allowed construct passes the gate`() {
        val ok = lambdas.filterKeys { it.startsWith("ok_") }
        assertEquals(source.lines().count { it.startsWith("fun ok_") && ("filter" in it || "onEach" in it) }, ok.size, ok.keys.toString())
        for ((name, l) in ok) assertNull(FusionGate.lambdaRefusal(l.function), name)
    }

    @Test
    fun `every refused construct is refused`() {
        val no = lambdas.filterKeys { it.startsWith("no_") }
        assertEquals(source.lines().count { it.startsWith("fun no_") && ("filter" in it || "onEach" in it) }, no.size, no.keys.toString())
        for ((name, l) in no) assertNotNull(FusionGate.lambdaRefusal(l.function), name)
    }

    @Test
    fun `the argument of take is gated as an expression`() {
        assertNull(FusionGate.expressionRefusal(takeArgs.getValue("ok_takeArgument")))
        assertNotNull(FusionGate.expressionRefusal(takeArgs.getValue("no_takeArgument")))
    }

    private fun go(dir: Path, source: String): String {
        val src = dir.resolve("src").also { Files.createDirectories(it) }.resolve("t.kt")
        Files.writeString(src, source)
        val r = Driver.compile(listOf(src), dir.resolve("out"), dir)
        assertTrue(r.ok, r.diagnostics.toString())
        return Files.readAllLines(dir.resolve("out/t.go")).filterNot { it.startsWith("//line") }.joinToString("\n")
    }

    @Test
    fun `a gated chain is one loop and a chain with an effect keeps one loop per stage`(@TempDir dir: Path) {
        val code = go(dir, "fun f(xs: List<Int>): List<Int> = xs.filter { it > 0 }.map { it * 2 }\n" +
            "fun g(xs: List<Int>): List<Int> = xs.filter { println(it); it > 0 }.map { it * 2 }\n")
        val f = code.substringAfter("func F(").substringBefore("\n}\n")
        val g = code.substringAfter("func G(").substringBefore("\n}\n")
        assertEquals(1, Regex("\\bfor\\b").findAll(f).count(), f)
        assertEquals(2, Regex("\\bfor\\b").findAll(g).count(), g)
    }

    @Test
    fun `a terminal with effects runs after the fused stages`(@TempDir dir: Path) {
        val code = go(dir, "fun f(xs: List<Int>, seen: MutableList<Int>) { xs.map { it + 1 }.filter { it !in seen }.forEach { seen.add(it) } }\n")
        val f = code.substringAfter("func F(").substringBefore("\n}\n")
        assertEquals(2, Regex("\\bfor\\b").findAll(f).count(), f) // the stages' loop into a list, then the forEach over it
    }
}
