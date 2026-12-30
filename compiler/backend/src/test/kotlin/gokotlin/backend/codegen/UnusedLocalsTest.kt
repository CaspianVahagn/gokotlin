package gokotlin.backend.codegen

import gokotlin.goast.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** P-830: Go's rule for "declared and not used", on hand-made Go. */
class UnusedLocalsTest {
    private val int = GoType.Named(null, "int")
    private fun id(n: String) = Ident(n)
    private fun call(f: String, vararg a: GoExpr) = Call(id(f), a.toList())
    private fun set(n: String, v: GoExpr) = Assign(listOf(id(n)), "=", listOf(v))
    private fun new(v: GoExpr, vararg n: String) = Assign(n.map(::id), ":=", listOf(v))
    private fun use(vararg n: String) = ExprStmt(Call(id("use"), n.map(::id)))
    private fun lit(vararg s: GoStmt, params: List<Param> = emptyList()) = FuncLit(Signature(params), Block(s.toList()))
    private fun print(s: List<GoStmt>) = Printer.print(FuncDecl(null, "f", body = Block(s)))

    private fun check(given: List<GoStmt>, want: List<GoStmt>, params: Set<String> = emptySet()) =
        assertEquals(print(want), print(UnusedLocals.body(Block(given), params, "rt").stmts))

    private fun unchanged(vararg s: GoStmt, params: Set<String> = emptySet()) = check(s.toList(), s.toList(), params)

    @Test
    fun `a variable that is only assigned is used by a blank assignment`() {
        check(listOf(new(call("g"), "x"), set("x", call("h"))), listOf(new(call("g"), "x"), set("_", id("x")), set("x", call("h"))))
        check(listOf(VarStmt("x", int), ExprStmt(lit(set("x", call("h"))))), listOf(VarStmt("x", int), set("_", id("x")), ExprStmt(lit(set("x", call("h"))))))
    }

    @Test
    fun `every other mention is a use`() {
        unchanged(new(call("g"), "x"), Assign(listOf(id("x")), "+=", listOf(call("h"))))
        unchanged(new(call("g"), "x"), IncDec(id("x"), true))
        unchanged(new(call("g"), "x"), Assign(listOf(Selector(id("x"), "F")), "=", listOf(call("h"))))
        unchanged(new(call("g"), "x"), ExprStmt(lit(use("x"))))
    }

    @Test
    fun `a mention belongs to the innermost declaration`() {
        val inner = Block(listOf(new(call("h"), "x"), use("x")))
        check(listOf(new(call("g"), "x"), inner), listOf(new(call("g"), "x"), set("_", id("x")), inner))
        val param = ExprStmt(lit(use("x"), params = listOf(Param("x", int))))
        check(listOf(new(call("g"), "x"), param), listOf(new(call("g"), "x"), set("_", id("x")), param))
        // the value of the inner one reads the outer one
        unchanged(new(call("g"), "x"), Block(listOf(new(call("h", id("x")), "x"), use("x"))))
    }

    @Test
    fun `a second short declaration in one block declares the new names alone`() {
        unchanged(new(call("g"), "a", "err"), use("a", "err"), new(call("h"), "b", "err"), use("b"))
        unchanged(new(call("h"), "b", "err"), use("b"), params = setOf("err"))
    }

    @Test
    fun `a temporary goes and its values are statements`() {
        check(listOf(new(call("g"), "_t1"), use("a")), listOf(ExprStmt(call("g")), use("a")))
        check(listOf(new(Selector(id("a"), "F"), "_t1"), use("a")), listOf(use("a")))
        check(listOf(new(call("g"), "x", "_t1"), use("x")), listOf(new(call("g"), "x", "_"), use("x")))
        check(listOf(new(call("g"), "_t1", "_")), listOf(Assign(listOf(id("_"), id("_")), "=", listOf(call("g")))))
        // `go vet` wants the result of some functions of other packages
        val sprint = Call(Selector(id("fmt"), "Sprint"), listOf(call("g")))
        check(listOf(new(sprint, "_t1")), listOf(set("_", sprint)))
    }

    @Test
    fun `an if that only held writes goes, and what only it read`() {
        val branch = If(cond = Binary("==", id("_t1"), id("nil")), then = Block(listOf(set("_t2", BasicLit.int(1)))), els = Block(listOf(set("_t2", BasicLit.int(2)))))
        check(listOf(new(call("g"), "_t1"), VarStmt("_t2", int), branch, use("a")), listOf(ExprStmt(call("g")), use("a")))
        val runs = branch.copy(els = Block(listOf(set("_t2", call("h")))))
        check(
            listOf(new(call("g"), "_t1"), VarStmt("_t2", int), runs),
            listOf(new(call("g"), "_t1"), If(cond = Binary("!=", id("_t1"), id("nil")), then = Block(listOf(ExprStmt(call("h")))))),
        )
    }

    @Test
    fun `the head of a statement gets a blank or no name`() {
        val xs = id("xs")
        check(listOf(ForRange(id("i"), id("x"), x = xs, body = Block(listOf(use("i"))))), listOf(ForRange(id("i"), x = xs, body = Block(listOf(use("i"))))))
        check(listOf(ForRange(id("i"), id("x"), x = xs, body = Block(listOf(use("x"))))), listOf(ForRange(id("_"), id("x"), x = xs, body = Block(listOf(use("x"))))))
        check(listOf(ForRange(id("_"), id("x"), x = xs, body = Block(listOf(use("a"))))), listOf(ForRange(x = xs, body = Block(listOf(use("a"))))))
        val case = TypeCase(listOf(int), listOf(use("a")))
        check(listOf(TypeSwitch(bind = "r", x = xs, cases = listOf(case))), listOf(TypeSwitch(x = xs, cases = listOf(case))))
        // a name that the body declares again is another variable
        val hidden = listOf(new(call("h"), "x"), use("x"))
        check(listOf(ForRange(id("_"), id("x"), x = xs, body = Block(hidden))), listOf(ForRange(id("_"), id("x"), x = xs, body = Block(listOf(set("_", id("x"))) + hidden))))
        val hides = TypeCase(listOf(int), hidden)
        check(listOf(TypeSwitch(bind = "x", x = xs, cases = listOf(case, hides))), listOf(TypeSwitch(bind = "x", x = xs, cases = listOf(case, hides.copy(body = listOf(set("_", id("x"))) + hidden)))))
        val receive = Unary("<-", id("ch"))
        check(
            listOf(Select(listOf(CommClause(new(receive, "v"), listOf(use("a"))), CommClause(new(receive, "v", "ok"), listOf(use("ok")))))),
            listOf(Select(listOf(CommClause(ExprStmt(receive), listOf(use("a"))), CommClause(new(receive, "_", "ok"), listOf(use("ok")))))),
        )
        check(
            listOf(If(init = new(call("g"), "v", "ok"), cond = id("ok"), then = Block(listOf(use("a"))))),
            listOf(If(init = new(call("g"), "_", "ok"), cond = id("ok"), then = Block(listOf(use("a"))))),
        )
    }
}
