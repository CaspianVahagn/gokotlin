package gokotlin.driver

import gokotlin.backend.codegen.IntrinsicCodegen
import gokotlin.backend.codegen.IntrinsicException
import gokotlin.backend.codegen.IntrinsicHoles
import gokotlin.backend.codegen.IntrinsicSpec
import gokotlin.goast.Assign
import gokotlin.goast.BasicLit
import gokotlin.goast.Block
import gokotlin.goast.FuncDecl
import gokotlin.goast.GoExpr
import gokotlin.goast.GoFile
import gokotlin.goast.GoType
import gokotlin.goast.Ident
import gokotlin.goast.ImportRegistry
import gokotlin.goast.Printer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** S2-06: the `@GoIntrinsic` template language, and what the generated Go of an intrinsic call looks like. */
class IntrinsicTest {
    private class Holes(private val args: List<List<GoExpr>>) : IntrinsicHoles {
        override val argCount: Int get() = args.size
        override fun args(n: Int): List<GoExpr> = args[n]
        override fun resultType(): GoType = GoType.Slice(GoType.Named(null, "int"))
        override fun typeArg(n: Int): GoType = GoType.Named(null, "string")
    }

    private fun expand(spec: IntrinsicSpec, vararg args: List<GoExpr>): String {
        val imports = ImportRegistry()
        val e = IntrinsicCodegen.expand(spec, Holes(args.toList()), imports, null)
        val stmt = Assign(listOf(Ident("_")), "=", listOf(e.value))
        val file = GoFile("main", imports.toImports(), listOf(FuncDecl(null, "main", body = Block(listOf(stmt)))))
        return Printer.print(file).substringAfter("_ = ").substringBefore("\n")
    }

    private fun v(name: String) = listOf<GoExpr>(Ident(name))
    private fun n(value: Long) = listOf<GoExpr>(BasicLit.int(value))

    @Test
    fun `a bare function name is a call with all arguments`() {
        assertEquals("strings.Repeat(s, 3)", expand(IntrinsicSpec("strings.Repeat", null), v("s"), n(3)))
        assertEquals("fmt.Println()", expand(IntrinsicSpec("fmt.Println", null)))
    }

    @Test
    fun `placeholders, slicing and operators`() {
        assertEquals("len(xs)", expand(IntrinsicSpec("len(\$0)", null), v("xs")))
        assertEquals("s[2:]", expand(IntrinsicSpec("\$0[\$1:]", null), v("s"), n(2)))
        assertEquals("b + a", expand(IntrinsicSpec("\$1 + \$0", null), v("a"), v("b")))
        assertEquals("len(xs) - 1", expand(IntrinsicSpec("len(\$0) - 1", null), v("xs")))
    }

    @Test
    fun `result type, type arguments and literals`() {
        assertEquals("[]int{1, 2}", expand(IntrinsicSpec("\$R{\$0}", null), listOf(BasicLit.int(1), BasicLit.int(2))))
        assertEquals("&[]string{}", expand(IntrinsicSpec("&[]\$T0{\$0}", null), emptyList()))
        assertEquals("map[int]struct{}{1: {}, 2: {}}".replace("map[int]struct{}", "[]int"), expand(IntrinsicSpec("\$R{\$0: {}}", null), listOf(BasicLit.int(1), BasicLit.int(2))))
    }

    @Test
    fun `the import of a qualified name is derived and shared`() {
        val imports = ImportRegistry()
        val holes = Holes(listOf(v("s")))
        IntrinsicCodegen.expand(IntrinsicSpec("strings.ToUpper", null), holes, imports, null)
        IntrinsicCodegen.expand(IntrinsicSpec("strings.ToLower", null), holes, imports, null)
        IntrinsicCodegen.expand(IntrinsicSpec("`math/rand`.Intn(\$0)", null), holes, imports, null)
        assertEquals(listOf("math/rand", "strings"), imports.toImports().map { it.path })
    }

    @Test
    fun `a template that cannot be expanded is an error, not wrong Go`() {
        assertThrows(IntrinsicException::class.java) { expand(IntrinsicSpec("f(\$1)", null), v("a")) } // no argument 1
        assertThrows(IntrinsicException::class.java) { expand(IntrinsicSpec("f(\$0", null), v("a")) }
        assertThrows(IntrinsicException::class.java) { expand(IntrinsicSpec("f(\$0 + 1)", null), listOf(Ident("a"), Ident("b"))) } // a vararg in a single place
    }

    @Test
    fun `use counts drive the evaluate-once temporaries`() {
        val spec = IntrinsicSpec("\$0 = append(\$0, \$1)", null)
        assertEquals(2, spec.uses(0, 2))
        assertEquals(1, spec.uses(1, 2))
        assertEquals(0, IntrinsicSpec("\$1", null).uses(0, 2))
        assertFalse(IntrinsicSpec("\$1 + \$0", null).inCallOrder(2))
        assertTrue(IntrinsicSpec("\$0[\$1:]", null).inCallOrder(2))
    }

    private fun go(dir: Path, kt: String): String {
        val src = dir.resolve("m.kt")
        Files.writeString(src, kt)
        val r = Driver.compile(listOf(src), dir.resolve("out"), dir)
        assertTrue(r.ok, r.diagnostics.toString())
        return Files.readString(dir.resolve("out/m.go"))
    }

    @Test
    fun `an intrinsic call is the Go call itself, with one import and no wrapper`(@TempDir dir: Path) {
        val text = go(dir, "fun main() {\n    println(\"a\".uppercase())\n    println(\"B\".lowercase())\n}\n")
        assertEquals(1, Regex("\"strings\"").findAll(text).count(), text)
        assertTrue("fmt.Println(strings.ToUpper(\"a\"))" in text, text)
        assertFalse(Regex("func (Uppercase|uppercase|Lowercase)").containsMatchIn(text), text)
    }

    @Test
    fun `a file that uses no intrinsic imports nothing`(@TempDir dir: Path) {
        val text = go(dir, "fun main() {\n    val x = 1 + 2\n    if (x > 2) { }\n}\n")
        // the only import is the runtime of the `defer rt.Uncaught()` that every main starts with (S4-02)
        val imports = Regex("(?m)^\\s*(?:import )?\"([^\"]+)\"$").findAll(text).map { it.groupValues[1] }.toList()
        assertEquals(listOf("github.com/CaspianVahagn/gokotlin/rt"), imports, text)
    }

    /**
     * P-520 (ADR-0061, "no use, no cost"): Go links what a program imports, and only `rt/grapheme` holds the Unicode tables (a Go test there checks that no other package of
     * `rt` imports it). So only the grapheme functions may name it, not the rest of the text functions.
     */
    @Test
    fun `only the grapheme functions import the package with the tables`(@TempDir dir: Path) {
        val pkg = "\"github.com/CaspianVahagn/gokotlin/rt/grapheme\""
        val others = listOf(
            "s.take(1)", "s.takeLast(1)", "s.dropLast(1)", "s.chunked(2)", "s.padStart(9)", "s.count()", "s.reversed()", "s.uppercase()", "s.trim()", "s.first()", "s.last()", "s.split(\"\")",
            "s.toCodePoints()", "s.utf16Length()", "s.utf16OffsetOf(1)", "s.indexOfUtf16Offset(1)", "s.compareToUtf16(\"a\")", "Regex(\"a\").find(s)?.value", "\"%5s\".format(s)",
        )
        val without = go(Files.createDirectory(dir.resolve("a")), "import gokotlin.text.*\nfun show(s: String) {\n${others.joinToString("\n") { "    println($it)" }}\n}\n")
        assertFalse("grapheme" in without, without)
        val graphemes = listOf(
            "graphemes().toList()", "graphemeCount()", "takeGraphemes(1)", "dropGraphemes(1)", "takeLastGraphemes(1)", "dropLastGraphemes(1)", "graphemeBoundaryBefore(1)", "graphemeBoundaryAfter(1)",
        )
        for ((i, call) in graphemes.withIndex()) {
            val text = go(Files.createDirectory(dir.resolve("g$i")), "import gokotlin.text.*\nfun show(s: String) { println(s.$call) }\n")
            assertTrue(pkg in text, text)
        }
    }

    @Test
    fun `collections leave no call of the stdlib behind`(@TempDir dir: Path) {
        val text = go(dir, "fun main() {\n    val xs = mutableListOf(1, 2)\n    xs.add(3)\n    println(xs.size + xs[0])\n    println(2 in xs)\n}\n")
        assertTrue("xs := []int{1, 2}" in text, text)
        assertTrue("xs = append(xs, 3)" in text, text)
        assertFalse(Regex("\\b(add|mutableListOf|listOf)\\(", RegexOption.IGNORE_CASE).containsMatchIn(text), text)
    }

    @Test
    fun `a list that two holders can see is a pointer to a slice`(@TempDir dir: Path) {
        val text = go(dir, "fun fill(l: MutableList<Int>) { l.add(1) }\nfun main() {\n    val xs = mutableListOf<Int>()\n    fill(xs)\n    println(xs.size)\n}\n")
        assertTrue("func Fill(l *[]int)" in text, text)
        assertTrue("*l = append(*l, 1)" in text, text)
        assertTrue("xs := &[]int{}" in text, text)
    }

    @Test
    fun `a body-less function without a mapping is reported with its position`(@TempDir dir: Path) {
        val src = dir.resolve("m.kt")
        Files.writeString(src, "@file:Suppress(\"NON_MEMBER_FUNCTION_NO_BODY\")\nfun unmapped(s: String): String\nfun main() { println(unmapped(\"x\")) }\n")
        val r = Driver.compile(listOf(src), dir.resolve("out"), dir)
        assertFalse(r.ok)
        assertTrue(r.diagnostics.any { "m.kt:3:22" in it && "@GoIntrinsic" in it }, r.diagnostics.toString())
    }
}
