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
    fun `a comparison with a length turns around and one of other values gets a not`() {
        fun guard(c: GoExpr) = fn(
            VarStmt("_t1", GoType.Pointer(GoType.Named(null, "int"))),
            If(cond = c, then = Block(listOf(assign("_t1", nil))), els = Block(listOf(assign("_t1", id("p"))))),
        )
        fun turned(c: GoExpr) = Printer.print(fn(VarStmt("_t1", GoType.Pointer(GoType.Named(null, "int"))), If(cond = c, then = Block(listOf(assign("_t1", id("p")))))))
        val len = Call(id("len"), listOf(id("xs")))
        assertEquals(turned(Binary("<", id("i"), len)), print(guard(Binary(">=", id("i"), len))))
        // `getOrNull`: `i < 0 || i >= len(xs)`
        val outside = Binary("||", Binary("<", id("i"), BasicLit.int(0)), Binary(">=", id("i"), len))
        assertEquals(turned(Binary("&&", Binary(">=", id("i"), BasicLit.int(0)), Binary("<", id("i"), len))), print(guard(outside)))
        // `x` and `n` may be floats: `!(x >= n)` is not `x < n` for a NaN
        val floats = Binary(">=", id("x"), id("n"))
        assertEquals(turned(Unary("!", floats)), print(guard(floats)))
        assertEquals(true, "!(x >= n)" in print(guard(floats)))
        val mixed = Binary("||", floats, Binary(">=", id("i"), len))
        assertEquals(turned(Unary("!", mixed)), print(guard(mixed)))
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

    // ------------------------------------------------------------ P-410 (Q710): `*new(T)` where it is only stored

    private fun zero(t: GoType) = Star(Call(id("new"), listOf(TypeExpr(t))))
    private val int64 = GoType.Named(null, "int64")
    private fun returning(result: GoType, vararg stmts: GoStmt) = FuncDecl(null, "f", sig = Signature(results = listOf(Param(null, result))), body = Block(stmts.toList()))

    @Test
    fun `a returned zero value is the untyped literal when the result has its type`() {
        assertEquals(Printer.print(returning(int64, Return(listOf(BasicLit.int(0))))), print(returning(int64, Return(listOf(zero(int64))))))
        val ptr = GoType.Pointer(int64)
        assertEquals(Printer.print(returning(ptr, Return(listOf(nil)))), print(returning(ptr, Return(listOf(zero(ptr))))))
        // a result of another type (an interface) keeps the type of the value
        assertEquals(Printer.print(returning(GoType.Any(), Return(listOf(Conversion(int64, BasicLit.int(0)))))), print(returning(GoType.Any(), Return(listOf(zero(int64))))))
        assertEquals(Printer.print(returning(GoType.Any(), Return(listOf(Conversion(ptr, nil))))), print(returning(GoType.Any(), Return(listOf(zero(ptr))))))
    }

    @Test
    fun `a stored zero value is a literal of its own type`() {
        val stored = fn(
            assign("n", zero(int64)),
            Assign(listOf(id("s")), ":=", listOf(zero(GoType.Named(null, "string")))),
            Assign(listOf(id("i")), ":=", listOf(zero(GoType.Named(null, "int")))),
            Assign(listOf(id("d")), ":=", listOf(zero(GoType.Named(null, "float64")))),
            Assign(listOf(id("b")), ":=", listOf(zero(GoType.Named(null, "bool")))),
            Assign(listOf(id("xs")), ":=", listOf(zero(GoType.Slice(GoType.Named(null, "string"))))),
            VarStmt("v", int64, zero(int64)),
            Assign(listOf(id("l")), ":=", listOf(CompositeLit(GoType.Slice(int64), listOf(zero(int64), zero(GoType.Named(null, "uint8")))))),
        )
        assertEquals(
            Printer.print(fn(
                assign("n", Conversion(int64, BasicLit.int(0))),
                Assign(listOf(id("s")), ":=", listOf(BasicLit.string(""))),
                Assign(listOf(id("i")), ":=", listOf(BasicLit.int(0))),
                Assign(listOf(id("d")), ":=", listOf(BasicLit(LitKind.FLOAT, "0.0"))),
                Assign(listOf(id("b")), ":=", listOf(id("false"))),
                Assign(listOf(id("xs")), ":=", listOf(Conversion(GoType.Slice(GoType.Named(null, "string")), nil))),
                VarStmt("v", int64, BasicLit.int(0)),
                Assign(listOf(id("l")), ":=", listOf(CompositeLit(GoType.Slice(int64), listOf(BasicLit.int(0), Conversion(GoType.Named(null, "uint8"), BasicLit.int(0)))))),
            )),
            print(stored),
        )
    }

    @Test
    fun `a zero value as an operand, an argument, an address or of a named type stays a run-time value`() {
        val kept = fn(
            assign("q", Binary("/", id("n"), zero(int64))),
            Assign(listOf(id("n")), "+=", listOf(zero(int64))),
            ExprStmt(Call(id("f"), listOf(zero(int64)))),
            assign("p", Unary("&", zero(int64))),
            assign("c", Call(id("len"), listOf(zero(GoType.Named(null, "string"))))),
            assign("d", zero(GoType.Named("time", "Duration"))),
            assign("e", zero(GoType.Named(null, "Color"))),
            assign("m", CompositeLit(GoType.Map(GoType.Named(null, "string"), int64), listOf(KeyValue(zero(GoType.Named(null, "string")), id("v"))))),
        )
        assertEquals(Printer.print(kept), print(kept))
    }

    private fun boxed(v: GoExpr) = Call(Selector(id("rt"), "Ptr"), listOf(v))
    private fun define(n: String, v: GoExpr) = Assign(listOf(id(n)), ":=", listOf(v))
    private val now = Call(Selector(id("time"), "Now"))

    @Test
    fun `P-546 a boxed struct whose every mention reads through the pointer is the struct`() {
        fun uses(read: GoExpr) = arrayOf<GoStmt>(
            ExprStmt(Call(Selector(id("time"), "Since"), listOf(read))),
            ExprStmt(FuncLit(Signature(), Block(listOf(ExprStmt(Call(Selector(id("b"), "Unix"))))))),
            Assign(listOf(Selector(id("b"), "F")), "=", listOf(id("v"))),
        )
        assertEquals(Printer.print(fn(define("b", now), *uses(id("b")))), print(fn(define("b", boxed(now)), *uses(Star(id("b"))))))
    }

    @Test
    fun `P-546 any other mention keeps the pointer`() {
        val through = ExprStmt(Call(id("f"), listOf(Star(id("b")))))
        val others = listOf(
            ExprStmt(Call(id("g"), listOf(id("b")))),
            If(cond = Binary("==", id("b"), nil), then = Block(listOf(Return()))),
            assign("c", id("b")),
            assign("b", boxed(now)),
            define("b", id("v")),
            Return(listOf(id("b"))),
            ExprStmt(CompositeLit(GoType.Slice(GoType.Named(null, "T")), listOf(id("b")))),
        )
        for (o in others) fn(define("b", boxed(now)), through, o).let { assertEquals(Printer.print(it), print(it)) }
        // the `rt` module under another name in this file: this `rt` is something else
        fn(define("b", boxed(now)), through).let { assertEquals(Printer.print(it), Printer.print(GoTidy.decls(listOf(it), "rt_2").single())) }
    }

    @Test
    fun `P-543 the temporary of a type switch is its operand unless something else reads it`() {
        val shape = Selector(id("b"), "Shape")
        fun switch(x: GoExpr, bind: String?, body: GoStmt) = TypeSwitch(bind = bind, x = x, cases = listOf(TypeCase(listOf(GoType.Pointer(GoType.Named(null, "Circle"))), listOf(body))))
        val use = Return(listOf(Selector(id("_t1"), "R")))
        assertEquals(Printer.print(fn(switch(shape, "_t1", use))), print(fn(define("_t1", shape), switch(id("_t1"), "_t1", use))))
        val after = fn(define("_t1", shape), switch(id("_t1"), "_t1", use), ExprStmt(Call(id("f"), listOf(id("_t1")))))
        assertEquals(Printer.print(after), print(after))
        val inside = fn(define("_t1", shape), switch(id("_t1"), null, use))
        assertEquals(Printer.print(inside), print(inside))
    }

    @Test
    fun `P-543 a temporary for a local that nobody names any more is that local`() {
        val loop = ForRange(key = id("x"), x = id("xs"), define = true, body = Block(listOf(assign("first", Unary("&", id("x"))), Break())))
        val declared = VarStmt("first", GoType.Pointer(GoType.Named(null, "int")))
        fun guard(n: String) = If(cond = Binary("==", id(n), nil), then = Block(listOf(Return())))
        assertEquals(Printer.print(fn(declared, loop, guard("first"))), print(fn(declared, loop, define("_t1", id("first")), guard("_t1"))))
        // the literal has a `_t1` of its own
        val own = define("g", FuncLit(Signature(), Block(listOf(define("_t1", id("v")), ExprStmt(Call(id("f"), listOf(id("_t1"))))))))
        assertEquals(Printer.print(fn(declared, loop, guard("first"), own)), print(fn(declared, loop, define("_t1", id("first")), guard("_t1"), own)))
        val captured = define("g", FuncLit(Signature(), Block(listOf(ExprStmt(Call(id("f"), listOf(id("_t1"))))))))
        assertEquals(true, "f(first)" in print(fn(declared, loop, define("_t1", id("first")), captured)))
        val kept = listOf(
            fn(declared, loop, define("_t1", id("first")), assign("first", nil), guard("_t1")),
            fn(declared, ExprStmt(Call(id("f"), listOf(Unary("&", id("first"))))), define("_t1", id("first")), guard("_t1")),
            fn(declared, define("g", FuncLit(Signature(), Block(listOf(assign("first", nil))))), define("_t1", id("first")), ExprStmt(Call(id("g"))), guard("_t1")),
            fn(loop, define("_t1", id("first")), guard("_t1")),
        )
        for (k in kept) assertEquals(Printer.print(k), print(k))
    }

    @Test
    fun `P-543 the copy of a new literal is the literal`() {
        fun ints(vararg v: Long, type: String = "int") = CompositeLit(GoType.Slice(GoType.Named(null, type)), v.map { BasicLit.int(it) })
        fun copy(to: GoExpr, from: GoExpr) = fn(define("xs", Call(id("append"), listOf(to, from), ellipsis = true)))
        assertEquals(Printer.print(fn(define("xs", ints(2, 1)))), print(copy(ints(), ints(2, 1))))
        for (k in listOf(copy(ints(), id("ys")), copy(ints(3), ints(2, 1)), copy(ints(type = "int64"), ints(2, 1)))) assertEquals(Printer.print(k), print(k))
    }
}
