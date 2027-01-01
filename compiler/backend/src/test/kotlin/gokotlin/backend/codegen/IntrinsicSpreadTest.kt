package gokotlin.backend.codegen

import gokotlin.goast.Assign
import gokotlin.goast.Block
import gokotlin.goast.Call
import gokotlin.goast.FuncDecl
import gokotlin.goast.GoExpr
import gokotlin.goast.GoFile
import gokotlin.goast.GoType
import gokotlin.goast.Ident
import gokotlin.goast.ImportRegistry
import gokotlin.goast.Printer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * P-308 (GK-116), P-871: a `vararg` placeholder that ends a builtin `append(...)` of a `@GoIntrinsic` template (`appendToFresh`, `&append($0, $1)`): its elements, or the
 * slice of a spread with `...`, and `append(f())` of no element is `f()`.
 */
class IntrinsicSpreadTest {
    /** [args] per placeholder; [spreads]: the slice that a placeholder with a spread stands for. */
    private class Holes(private val args: List<List<GoExpr>>, private val spreads: Map<Int, GoExpr> = emptyMap()) : IntrinsicHoles {
        override val argCount: Int get() = args.size
        override fun args(n: Int): List<GoExpr> = if (n in spreads) error("a spread placeholder read as elements") else args[n]
        override fun spread(n: Int): GoExpr? = spreads[n]
        override fun spreadLiteral(n: Int): GoExpr? = spreads[n]
        override fun resultType(): GoType = GoType.Pointer(GoType.Slice(GoType.Named(null, "string")))
        override fun typeArg(n: Int): GoType = GoType.Named(null, "string")
    }

    private fun expand(template: String, holes: IntrinsicHoles): String {
        val imports = ImportRegistry()
        val e = IntrinsicCodegen.expand(IntrinsicSpec(template, null), holes, imports, null)
        val file = GoFile("main", imports.toImports(), listOf(FuncDecl(null, "main", body = Block(listOf(Assign(listOf(Ident("_")), "=", listOf(e.value)))))))
        return Printer.print(file).substringAfter("_ = ").substringBefore("\n")
    }

    private val environ: GoExpr = Call(Ident("environ"), emptyList())

    @Test
    fun `the elements of the vararg are the values that append appends`() {
        assertEquals("append(environ(), a, b)", expand("append(\$0, \$1)", Holes(listOf(listOf(environ), listOf(Ident("a"), Ident("b"))))))
    }

    @Test
    fun `a spread is the slice with an ellipsis, also under the box of a new list`() {
        val holes = Holes(listOf(listOf(environ), emptyList()), mapOf(1 to Ident("kv")))
        assertEquals("append(environ(), kv...)", expand("append(\$0, \$1)", holes))
        assertEquals("rt.Ptr(append(environ(), kv...))", expand("&append(\$0, \$1)", holes))
    }

    @Test
    fun `append of no element is the call itself`() {
        val holes = Holes(listOf(listOf(environ), emptyList()))
        assertEquals("environ()", expand("append(\$0, \$1)", holes))
        assertEquals("rt.Ptr(environ())", expand("&append(\$0, \$1)", holes))
    }

    @Test
    fun `append of no element to a variable stays append, its box is no address of the variable`() {
        assertEquals("rt.Ptr(append(xs))", expand("&append(\$0, \$1)", Holes(listOf(listOf(Ident("xs")), emptyList()))))
    }

    @Test
    fun `a spread placeholder outside the end of append is read as elements`() {
        // the first argument of append and a place that is not the last never take the slice of a spread: the placeholder's elements are asked for (here: the stub fails)
        val holes = Holes(listOf(listOf(Ident("a")), listOf(Ident("b"))), mapOf(0 to Ident("xs")))
        val failure = runCatching { expand("append(\$0, \$1)", holes) }.exceptionOrNull()
        assertEquals("a spread placeholder read as elements", failure?.message)
        val other = Holes(listOf(listOf(Ident("a")), listOf(Ident("b"))), mapOf(1 to Ident("xs")))
        assertEquals("a spread placeholder read as elements", runCatching { expand("fmt.Println(\$1, \$0)", other) }.exceptionOrNull()?.message)
    }

    /** P-871 */
    @Test
    fun `a spread is the last argument of a package function, and the slice that stands for a slice literal`() {
        val holes = Holes(listOf(listOf(Ident("ctx")), emptyList()), mapOf(1 to Ident("xs")))
        assertEquals("rt.JoinAll(ctx, xs...)", expand("`github.com/CaspianVahagn/gokotlin/rt`.JoinAll(\$0, \$1)", holes))
        assertEquals("rt.LinkedSetOf[string](xs...)", expand("`github.com/CaspianVahagn/gokotlin/rt`.LinkedSetOf[\$T0](\$1)", holes))
        assertEquals("xs", expand("[]\$T0{\$1}", holes))
    }
}
