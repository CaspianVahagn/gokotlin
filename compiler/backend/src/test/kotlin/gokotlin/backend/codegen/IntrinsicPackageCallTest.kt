package gokotlin.backend.codegen

import gokotlin.goast.Assign
import gokotlin.goast.BasicLit
import gokotlin.goast.Block
import gokotlin.goast.Conversion
import gokotlin.goast.FuncDecl
import gokotlin.goast.GoExpr
import gokotlin.goast.GoFile
import gokotlin.goast.GoType
import gokotlin.goast.Ident
import gokotlin.goast.ImportRegistry
import gokotlin.goast.LitKind
import gokotlin.goast.Printer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-393 (Q940): a placeholder that is an argument of a function of a Go package in a `@GoIntrinsic` template is read through
 * [IntrinsicHoles.packageCallArgs] (where a constant typed for an `any` element is `any(int64(3))`, so Go infers no conflicting type argument); a builtin,
 * an index, a method, a composite literal and (P-394) a function whose parameter is `any` itself read [IntrinsicHoles.args].
 */
class IntrinsicPackageCallTest {
    private val typed: GoExpr = Conversion(GoType.Named(null, "int64"), BasicLit(LitKind.INT, "3"))

    /** Argument 1 is the typed constant; [IntrinsicHoles.packageCallArgs] marks it as the `any` of a package call. */
    private class Holes(private val args: List<List<GoExpr>>) : IntrinsicHoles {
        override val argCount: Int get() = args.size
        override fun args(n: Int): List<GoExpr> = args[n]
        override fun packageCallArgs(n: Int): List<GoExpr> = if (n == 1) args[n].map { Conversion(GoType.Any(), it) } else args[n]
        override fun resultType(): GoType = GoType.Named(null, "bool")
        override fun typeArg(n: Int): GoType = GoType.Any()
    }

    private fun expand(template: String, into: String? = null): String {
        val imports = ImportRegistry()
        val e = IntrinsicCodegen.expand(IntrinsicSpec(template, into), Holes(listOf(listOf(Ident("xs")), listOf(typed), listOf(BasicLit(LitKind.INT, "0")))), imports, null)
        val stmt = Assign(listOf(e.place ?: Ident("_")), "=", listOf(e.value))
        val file = GoFile("main", imports.toImports(), listOf(FuncDecl(null, "main", body = Block(listOf(stmt)))))
        return Printer.print(file).substringAfter("func main() {\n").substringBefore("\n").trim()
    }

    @Test
    fun `an argument of a package function is the any of the hole`() {
        assertEquals("xs = slices.Insert(xs, 0, any(int64(3)))", expand("slices.Insert(\$0, \$2, \$1)", into = "\$0"))
        assertEquals("_ = rt.GetOrDefault(xs, 0, any(int64(3)))", expand("`github.com/CaspianVahagn/gokotlin/rt`.GetOrDefault(\$0, \$2, \$1)"))
    }

    @Test
    fun `a package function whose parameter is any itself takes the hole as it is`() {
        assertEquals("_ = rt.ListContains(xs, int64(3))", expand("`github.com/CaspianVahagn/gokotlin/rt`.ListContains(\$0, \$1)"))
        assertEquals("_ = rt.ListIndexOf(xs, int64(3))", expand("`github.com/CaspianVahagn/gokotlin/rt`.ListIndexOf(\$0, \$1)"))
    }

    /** P-394: every function of [ANY_PARAMETER_FUNCTIONS] is a function of `rt` whose second parameter is `x any`, which Go infers nothing from. */
    @Test
    fun `the any parameter functions take an any in rt`() {
        val rt = Path.of("../..").toAbsolutePath().normalize().resolve("rt") // test working dir is compiler/backend
        val sources = Files.list(rt).use { files -> files.filter { it.toString().endsWith(".go") && !it.toString().endsWith("_test.go") }.toList() }.joinToString("\n") { Files.readString(it) }
        for ((path, name) in ANY_PARAMETER_FUNCTIONS) {
            assertEquals(Templates.RT, path)
            assertTrue(Regex("""func $name\[E any]\(xs \[]E, x any[,)]""").containsMatchIn(sources), "rt.$name does not take `x any`")
        }
    }

    @Test
    fun `a builtin, an index, a method and a literal take the hole as it is`() {
        assertEquals("xs = append(xs, int64(3))", expand("append(\$0, \$1)", into = "\$0"))
        assertEquals("xs[0] = int64(3)", expand("\$1", into = "\$0[\$2]"))
        assertEquals("_ = xs.Put(0, int64(3))", expand("\$0.Put(\$2, \$1)"))
        assertEquals("_ = []any{int64(3)}", expand("[]any{\$1}"))
    }

    @Test
    fun `only the direct arguments of the package call, not those of a nested builtin`() {
        assertEquals("_ = fmt.Sprint(len(xs), any(int64(3)), append(xs, int64(3)))", expand("fmt.Sprint(len(\$0), \$1, append(\$0, \$1))"))
    }
}
