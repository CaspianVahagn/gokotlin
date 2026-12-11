package gokotlin.backend.codegen

import gokotlin.goast.Assign
import gokotlin.goast.Block
import gokotlin.goast.FuncDecl
import gokotlin.goast.GoExpr
import gokotlin.goast.GoFile
import gokotlin.goast.GoType
import gokotlin.goast.Ident
import gokotlin.goast.ImportRegistry
import gokotlin.goast.Printer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** P-197: `&` in a `@GoIntrinsic` template. Go takes the address of a composite literal or a variable, not of a call: `&f(x)` is the box `rt.Ptr(f(x))`. */
class IntrinsicAddressTest {
    private class Holes(private val args: List<List<GoExpr>>) : IntrinsicHoles {
        override val argCount: Int get() = args.size
        override fun args(n: Int): List<GoExpr> = args[n]
        override fun resultType(): GoType = GoType.Pointer(GoType.Slice(GoType.Named(null, "int")))
        override fun typeArg(n: Int): GoType = GoType.Named(null, "int")
    }

    /** The Go text of [template] expanded with the arguments [args], and the import paths the expansion registered. */
    private fun expand(template: String, vararg args: String): Pair<String, List<String>> {
        val imports = ImportRegistry()
        val e = IntrinsicCodegen.expand(IntrinsicSpec(template, null), Holes(args.map { listOf<GoExpr>(Ident(it)) }), imports, null)
        val file = GoFile("main", imports.toImports(), listOf(FuncDecl(null, "main", body = Block(listOf(Assign(listOf(Ident("_")), "=", listOf(e.value)))))))
        return Printer.print(file).substringAfter("_ = ").substringBefore("\n") to imports.toImports().map { it.path }
    }

    @Test
    fun `the address of a call written in the template is the box rt Ptr`() {
        val (text, imports) = expand("&append([]\$T0{}, \$0...)", "xs")
        assertEquals("rt.Ptr(append([]int{}, xs...))", text)
        assertEquals(listOf(Templates.RT), imports)
    }

    @Test
    fun `the copy without the address is the call alone`() {
        val (text, imports) = expand("append([]\$T0{}, \$0...)", "xs")
        assertEquals("append([]int{}, xs...)", text)
        assertEquals(emptyList<String>(), imports)
    }

    @Test
    fun `the address of a literal or of an argument stays Go's operator`() {
        assertEquals("&[]int{}", expand("&[]\$T0{}").first)
        assertEquals("&x", expand("&\$0", "x").first)
        assertEquals("&[]int{a, b}", expand("&[]\$T0{\$0, \$1}", "a", "b").first)
    }
}
