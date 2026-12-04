package gokotlin.goast

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.writeText

class RunGoTest {
    @TempDir
    lateinit var dir: Path

    private fun goRun(file: GoFile): String {
        val src = Gofmt.format(Printer.print(file))
        dir.resolve("go.mod").writeText("module tmp\n\ngo 1.26\n")
        dir.resolve("main.go").writeText(src)
        val p = ProcessBuilder("go", "run", ".").directory(dir.toFile()).redirectErrorStream(true).start()
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        check(p.waitFor(120, TimeUnit.SECONDS)) { "go run timed out" }
        assertEquals(0, p.exitValue(), "go run failed:\n$out\n--- source ---\n$src")
        return out
    }

    @Test
    fun hello() {
        val reg = ImportRegistry()
        val fmt = reg.use("fmt")
        val file = GoFile(
            "main", reg.toImports(),
            listOf(FuncDecl(null, "main", body = blk(exprStmt(pkgCall(fmt, "Println", str("hi")))))),
        )
        assertEquals("hi\n", goRun(file))
    }

    @Test
    fun fib() {
        val n = id("n")
        val fibDecl = FuncDecl(
            null, "fib", sig = Signature(listOf(Param("n", INT)), listOf(Param(null, INT))),
            body = blk(
                If(cond = bin("<", n, lit(2)), then = blk(Return(listOf(n)))),
                Return(listOf(bin("+", call(id("fib"), bin("-", n, lit(1))), call(id("fib"), bin("-", n, lit(2)))))),
            ),
        )
        val i = id("i")
        val mainDecl = FuncDecl(
            null, "main",
            body = blk(
                VarStmt("i", null, lit(0)),
                For(cond = bin("<", i, lit(10)), body = blk(
                    exprStmt(pkgCall("fmt", "Println", call(id("fib"), i))),
                    IncDec(i, true),
                )),
            ),
        )
        val file = GoFile("main", listOf(GoImport("fmt")), listOf(fibDecl, mainDecl))
        assertEquals("0\n1\n1\n2\n3\n5\n8\n13\n21\n34\n", goRun(file))
    }

    @Test
    fun controlFlowProgramRuns() {
        // exercises switch, type switch, select, closures, labels, generics end to end
        val any = GoType.Any()
        val describe = FuncDecl(
            null, "describe", sig = Signature(listOf(Param("v", any)), listOf(Param(null, STRING))),
            body = blk(
                TypeSwitch(bind = null, x = id("v"), cases = listOf(
                    TypeCase(listOf(INT), listOf(Return(listOf(str("int"))))),
                    TypeCase(listOf(STRING), listOf(Return(listOf(str("string"))))),
                    TypeCase(null, listOf(Return(listOf(str("other"))))),
                )),
            ),
        )
        val mapFn = FuncDecl(
            null, "apply", listOf(TypeParam("T", any)),
            Signature(listOf(Param("x", named("T")), Param("f", GoType.Func(Signature(listOf(Param(null, named("T"))), listOf(Param(null, named("T"))))))), listOf(Param(null, named("T")))),
            blk(Return(listOf(call(id("f"), id("x"))))),
        )
        val main = FuncDecl(
            null, "main",
            body = blk(
                exprStmt(pkgCall("fmt", "Println", call(id("describe"), lit(1)), call(id("describe"), str("s")), call(id("describe"), id("nil")))),
                define("ch", call(id("make"), TypeExpr(GoType.Chan(ChanDir.BOTH, INT)), lit(1))),
                Send(id("ch"), lit(7)),
                Select(listOf(
                    CommClause(define("v", Unary("<-", id("ch"))), listOf(exprStmt(pkgCall("fmt", "Println", id("v"))))),
                    CommClause(null, listOf(exprStmt(pkgCall("fmt", "Println", str("none"))))),
                )),
                Labeled("outer", ForRange(id("i"), null, true, lit(3), blk(
                    ForRange(id("j"), null, true, lit(3), blk(
                        If(cond = bin("==", id("j"), lit(1)), then = blk(Continue("outer"))),
                        exprStmt(pkgCall("fmt", "Println", id("i"), id("j"))),
                    )),
                ))),
                exprStmt(pkgCall("fmt", "Println", Call(id("apply"), listOf(lit(4), FuncLit(
                    Signature(listOf(Param("n", INT)), listOf(Param(null, INT))),
                    blk(Return(listOf(bin("*", id("n"), id("n"))))),
                )), targs = listOf(INT)))),
            ),
        )
        val out = goRun(GoFile("main", listOf(GoImport("fmt")), listOf(describe, mapFn, main)))
        assertEquals("int string other\n7\n0 0\n1 0\n2 0\n16\n", out)
    }
}
