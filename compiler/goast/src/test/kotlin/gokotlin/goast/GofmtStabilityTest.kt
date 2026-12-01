package gokotlin.goast

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class GofmtStabilityTest {
    private fun sample() = mainFile(
        define("x", bin("+", bin("*", lit(1), lit(2)), lit(3))),
        If(cond = bin("<", id("x"), lit(9)), then = blk(exprStmt(pkgCall("fmt", "Println", id("x")))), els = blk(Return())),
        For(define("i", lit(0)), bin("<", id("i"), lit(3)), IncDec(id("i"), true), blk(exprStmt(call(id("f"), id("i"))))),
        Switch(tag = id("x"), cases = listOf(CaseClause(listOf(lit(1)), listOf(Return())), CaseClause(null, emptyList()))),
        imports = listOf(GoImport("fmt")),
        decls = listOf(TypeDecl("T", type = GoType.Struct(listOf(Field("a", INT), Field("bcd", STRING))))),
    )

    @Test
    fun gofmtIsIdempotentOnPrinterOutput() {
        val printed = Printer.print(sample())
        val once = Gofmt.format(printed)
        assertEquals(once, Gofmt.format(once))
        assertEquals(printed, once)
    }

    @Test
    fun gofmtKeepsLineCountAndOrderOfMessyInput() {
        // Even for sloppy-but-already-line-broken source gofmt must not move lines (//line relies on it).
        val messy = "package p\n\nfunc f( a int,b int ) int {\nreturn a+b*2\n}\n"
        val out = Gofmt.format(messy)
        assertEquals("package p\n\nfunc f(a int, b int) int {\n\treturn a + b*2\n}\n", out)
        assertEquals(messy.lines().size, out.lines().size)
    }

    @Test
    fun syntaxErrorReportsStderr() {
        val e = assertThrows<GofmtException> { Gofmt.format("package p\nfunc {") }
        assertTrue(e.message!!.contains("gofmt failed"), e.message)
    }

    @Test
    fun missingBinaryIsNamed() {
        val e = assertThrows<GofmtException> { Gofmt("gofmt-does-not-exist-xyz").format("package p\n") }
        assertTrue(e.message!!.contains("gofmt-does-not-exist-xyz") && e.message!!.contains("PATH"), e.message)
        val real = assertThrows<GofmtException> { Gofmt("definitely-missing-gofmt").format("") }
        assertTrue(real.message!!.contains("not found"))
    }
}
