package gokotlin.goast

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ScopeNamesTest {
    private fun sum(param: String, local: String = "total"): FuncDecl = FuncDecl(
        null, "checksum", sig = Signature(listOf(Param(param, GoType.Slice(GoType.Named(null, "int8")))), listOf(Param(null, GoType.Named(null, "int")))),
        body = Block(listOf(
            Assign(listOf(Ident(local)), ":=", listOf(BasicLit.int(0L))),
            ForRange(Ident("_"), Ident("b"), x = Ident(param), body = Block(listOf(Assign(listOf(Ident(local)), "+=", listOf(Conversion(GoType.Named(null, "int"), Ident("b"))))))),
            Return(listOf(Ident(local))),
        )),
    )

    @Test
    fun namesInScopePositionsOnly() {
        val d = FuncDecl(Receiver("s", GoType.Pointer(GoType.Named(null, "Sq"))), "Area", sig = Signature(results = listOf(Param(null, GoType.Any()))),
            body = Block(listOf(Labeled("loop", For(body = Block(listOf(Break("loop"))))), Return(listOf(Selector(Ident("s"), "side"))))))
        // the selected field, the label and the declared name are not names of a scope; `any` is
        assertEquals(setOf("s", "Sq", "any"), ScopeNames.of(listOf(d)))
        val lit = VarDecl("x", init = Call(Selector(Ident("strings"), "ToUpper"), listOf(BasicLit.string("bytes"))))
        assertEquals(setOf("strings"), ScopeNames.of(listOf(lit)))
    }

    @Test
    fun renamingOfOneNameIsRecognised() {
        assertTrue(ScopeNames.renamedOnly(listOf(sum("bytes_")), listOf(sum("bytes")), mapOf("bytes_" to "bytes")))
        assertTrue(ScopeNames.renamedOnly(listOf(sum("bytes_")), listOf(sum("bytes_")), mapOf("bytes_" to "bytes")))
    }

    @Test
    fun aRenamingNotAskedForIsNot() {
        assertFalse(ScopeNames.renamedOnly(listOf(sum("bytes_")), listOf(sum("bytes")), emptyMap()))
        assertFalse(ScopeNames.renamedOnly(listOf(sum("bytes_", "total")), listOf(sum("bytes", "sum")), mapOf("bytes_" to "bytes")))
    }

    @Test
    fun twoNamesNeverMerge() {
        // the local `total` and the parameter both become `total`: what was two declarations would be one name
        assertFalse(ScopeNames.renamedOnly(listOf(sum("total_", "total")), listOf(sum("total", "total")), mapOf("total_" to "total")))
        // one name of before split in two after: a use that stays and one that is renamed
        val before = listOf(VarDecl("bytes_", init = Ident("bytes_")))
        val after = listOf(VarDecl("bytes", init = Ident("bytes_")))
        assertFalse(ScopeNames.renamedOnly(before, after, mapOf("bytes_" to "bytes")))
    }

    @Test
    fun aLocalMayTakeTheNameOfItsOwnFunction() {
        // `func total(...) { total := 0 ... }`: the body names no `total` of the package
        val before = FuncDecl(null, "total", body = Block(listOf(Assign(listOf(Ident("total_")), ":=", listOf(BasicLit.int(0L))), Return(listOf(Ident("total_"))))))
        val after = before.copy(body = Block(listOf(Assign(listOf(Ident("total")), ":=", listOf(BasicLit.int(0L))), Return(listOf(Ident("total"))))))
        assertTrue(ScopeNames.renamedOnly(listOf(before), listOf(after), mapOf("total_" to "total")))
        // a recursive call is a use: the renaming would capture it
        val recursive = before.copy(body = Block(listOf(Assign(listOf(Ident("total_")), ":=", listOf(Call(Ident("total"), emptyList()))))))
        val captured = before.copy(body = Block(listOf(Assign(listOf(Ident("total")), ":=", listOf(Call(Ident("total"), emptyList()))))))
        assertFalse(ScopeNames.renamedOnly(listOf(recursive), listOf(captured), mapOf("total_" to "total")))
        assertTrue("total" in ScopeNames.of(listOf(recursive)))
        // a renamed declaration name is no renaming of locals
        assertFalse(ScopeNames.renamedOnly(listOf(before), listOf(before.copy(name = "total2")), emptyMap()))
    }

    @Test
    fun anythingElseThatDiffersIsNoRenaming() {
        val a = listOf(VarDecl("x", init = BasicLit.int(1L)))
        assertFalse(ScopeNames.renamedOnly(a, listOf(VarDecl("x", init = BasicLit.int(2L))), emptyMap()))
        assertFalse(ScopeNames.renamedOnly(a, listOf(VarDecl("x", init = BasicLit.int(1L)), VarDecl("y", init = BasicLit.int(1L))), emptyMap()))
        assertFalse(ScopeNames.renamedOnly(listOf(Selector(Ident("p"), "bytes_")), listOf(Selector(Ident("p"), "bytes")), mapOf("bytes_" to "bytes")))
        assertFalse(ScopeNames.renamedOnly(listOf(Ident("x", SourcePos("a.kt", 1, 1))), listOf(Ident("x", SourcePos("a.kt", 2, 1))), emptyMap()))
    }
}
