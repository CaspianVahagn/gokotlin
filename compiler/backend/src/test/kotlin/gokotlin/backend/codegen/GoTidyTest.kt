package gokotlin.backend.codegen

import gokotlin.goast.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GoTidyTest {
    private fun id(n: String) = Ident(n)
    private fun assign(n: String, v: GoExpr) = Assign(listOf(id(n)), "=", listOf(v))
    private val nil = id("nil")
    private fun fn(vararg stmts: GoStmt) = FuncDecl(null, "f", body = Block(stmts.toList()))
    private fun print(d: GoDecl) = Printer.print(GoTidy.decls(listOf(d)).single())

    @Test
    fun `nil right after the declaration goes and the empty then becomes the negated test`() {
        val d = fn(
            VarStmt("_t2", GoType.Pointer(GoType.Named(null, "Mid"))),
            If(cond = Binary("==", id("_t1"), nil), then = Block(listOf(assign("_t2", nil))), els = Block(listOf(assign("_t2", Selector(id("_t1"), "Mid"))))),
            Return(listOf(id("_t2"))),
        )
        assertEquals(
            Printer.print(fn(
                VarStmt("_t1", GoType.Pointer(GoType.Named(null, "Mid"))),
                If(cond = Binary("!=", id("_t2"), nil), then = Block(listOf(assign("_t1", Selector(id("_t2"), "Mid"))))),
                Return(listOf(id("_t1"))),
            )),
            print(d),
        )
    }

    @Test
    fun `a test that names the variable or an assignment after another statement keeps the nil`() {
        val mentioned = fn(
            VarStmt("_t1", GoType.Pointer(GoType.Named(null, "int"))),
            If(cond = Binary("==", id("_t1"), nil), then = Block(listOf(assign("_t1", nil)))),
        )
        assertEquals(Printer.print(mentioned), print(mentioned))
        val later = fn(
            VarStmt("_t1", GoType.Pointer(GoType.Named(null, "int"))),
            If(cond = id("c"), then = Block(listOf(ExprStmt(Call(id("g"))), assign("_t1", nil))), els = Block(listOf(assign("_t1", id("p"))))),
        )
        assertEquals(Printer.print(later), print(later))
        val initialised = fn(
            VarStmt("_t1", GoType.Pointer(GoType.Named(null, "int")), id("p")),
            If(cond = id("c"), then = Block(listOf(assign("_t1", nil)))),
        )
        assertEquals(Printer.print(initialised), print(initialised))
    }

    @Test
    fun `switch cases drop the nil too`() {
        val d = fn(
            VarStmt("x", GoType.Pointer(GoType.Named(null, "int"))),
            Switch(tag = id("k"), cases = listOf(CaseClause(listOf(BasicLit.int(1)), listOf(assign("x", nil))), CaseClause(null, listOf(assign("x", id("p")))))),
        )
        assertEquals(
            Printer.print(fn(
                VarStmt("x", GoType.Pointer(GoType.Named(null, "int"))),
                Switch(tag = id("k"), cases = listOf(CaseClause(listOf(BasicLit.int(1)), emptyList()), CaseClause(null, listOf(assign("x", id("p")))))),
            )),
            print(d),
        )
    }

    @Test
    fun `temporaries are numbered in order of appearance, one name for one name, literals included`() {
        val d = fn(
            Assign(listOf(id("_t4")), ":=", listOf(Call(id("a")))),
            Assign(listOf(id("_t2")), ":=", listOf(FuncLit(Signature(), Block(listOf(Assign(listOf(id("_t9")), ":=", listOf(id("_t4"))), ExprStmt(Call(id("g"), listOf(id("_t9"))))))))),
            ExprStmt(Call(id("h"), listOf(id("_t4"), id("_t2")))),
        )
        assertEquals(
            Printer.print(fn(
                Assign(listOf(id("_t1")), ":=", listOf(Call(id("a")))),
                Assign(listOf(id("_t2")), ":=", listOf(FuncLit(Signature(), Block(listOf(Assign(listOf(id("_t3")), ":=", listOf(id("_t1"))), ExprStmt(Call(id("g"), listOf(id("_t3"))))))))),
                ExprStmt(Call(id("h"), listOf(id("_t1"), id("_t2")))),
            )),
            print(d),
        )
    }

    private val ptr = GoType.Pointer(GoType.Named(null, "int"))
    private fun found(n: String) = Assign(listOf(id(n)), "=", listOf(Call(Selector(id("rt"), "Ptr"), listOf(id("it")))))
    private fun search(n: String, afterInner: GoStmt, innerExit: GoStmt = Break("loop"), continueOuter: Boolean = false) = fn(
        VarStmt(n, ptr),
        Labeled("loop", For(body = Block(listOfNotNull(
            ForRange(key = id("it"), x = id("xs"), body = Block(listOf(If(cond = id("c"), then = Block(listOf(found(n), innerExit)))))),
            if (continueOuter) If(cond = id("d"), then = Block(listOf(Continue("loop")))) else null,
            afterInner,
            Break(),
        )))),
        ExprStmt(Call(id("use"), listOf(id(n)))),
    )

    @Test
    fun `a loop that runs once, whose inner writes leave it at once, drops the nil after them`() {
        assertEquals(Printer.print(fn(
            VarStmt("_t1", ptr),
            Labeled("loop", For(body = Block(listOf(
                ForRange(key = id("it"), x = id("xs"), body = Block(listOf(If(cond = id("c"), then = Block(listOf(found("_t1"), Break("loop"))))))),
                Break(),
            )))),
            ExprStmt(Call(id("use"), listOf(id("_t1")))),
        )), print(search("_t1", assign("_t1", nil))))
    }

    @Test
    fun `a write that does not leave the loop, a continue to it or a goto keeps the nil`() {
        val stays = search("_t1", assign("_t1", nil), innerExit = Break())
        assertEquals(Printer.print(stays), print(stays))
        val continued = search("_t1", assign("_t1", nil), continueOuter = true)
        assertEquals(Printer.print(continued), print(continued))
        val withGoto = fn(
            VarStmt("_t1", ptr),
            ExprStmt(Call(id("g"))),
            If(cond = id("c"), then = Block(listOf(assign("_t1", nil))), els = Block(listOf(Goto("again")))),
        )
        assertEquals(Printer.print(withGoto), print(withGoto))
    }

    @Test
    fun `statements that do not name the variable keep it at zero`() {
        val d = fn(
            VarStmt("_t1", ptr),
            ExprStmt(Call(id("g"))),
            For(body = Block(listOf(If(cond = Binary("==", Call(id("len"), listOf(id("xs"))), BasicLit.int(0)), then = Block(listOf(assign("_t1", nil), Break()))), found("_t1"), Break()))),
        )
        assertEquals(Printer.print(fn(
            VarStmt("_t1", ptr),
            ExprStmt(Call(id("g"))),
            For(body = Block(listOf(If(cond = Binary("==", Call(id("len"), listOf(id("xs"))), BasicLit.int(0)), then = Block(listOf(Break()))), found("_t1"), Break()))),
        )), print(d))
        val passed = fn(VarStmt("_t1", ptr), ExprStmt(Call(id("g"), listOf(Unary("&", id("_t1"))))), If(cond = id("c"), then = Block(listOf(assign("_t1", nil)))))
        assertEquals(Printer.print(passed), print(passed))
    }

    @Test
    fun `a package-level _t name leaves the numbers alone`() {
        val d = fn(Assign(listOf(id("_t5")), ":=", listOf(id("_t3"))), ExprStmt(Call(id("g"), listOf(id("_t5")))))
        val out = GoTidy.decls(listOf(d, VarDecl("_t3", init = BasicLit.int(1))))
        assertEquals(Printer.print(d), Printer.print(out[0]))
    }

    @Test
    fun `star of an address is the place itself, read or written, but not of a composite literal`() {
        // P-320 (RW-15): `*&os.Args`, `*&s.Hits = 10`
        val args = Selector(id("os"), "Args")
        val hits = Selector(id("s"), "Hits")
        val lit = CompositeLit(GoType.Named(null, "T"))
        val d = fn(
            ExprStmt(Call(id("f"), listOf(Star(Unary("&", args))))),
            Assign(listOf(Star(Unary("&", hits))), "=", listOf(Binary("+", Star(Unary("&", hits)), BasicLit.int(5)))),
            ExprStmt(Call(Selector(Paren(Star(Unary("&", id("x")))), "M"))),
            ExprStmt(Call(Selector(Paren(Star(Unary("&", lit))), "M"))),
        )
        assertEquals(
            Printer.print(fn(
                ExprStmt(Call(id("f"), listOf(args))),
                Assign(listOf(hits), "=", listOf(Binary("+", hits, BasicLit.int(5)))),
                ExprStmt(Call(Selector(id("x"), "M"))),
                ExprStmt(Call(Selector(Paren(Star(Unary("&", lit))), "M"))),
            )),
            print(d),
        )
    }
}
