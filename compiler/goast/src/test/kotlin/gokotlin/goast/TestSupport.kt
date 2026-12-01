package gokotlin.goast

import org.junit.jupiter.api.Assertions.assertEquals

internal fun id(n: String) = Ident(n)
internal fun lit(v: Long) = BasicLit.int(v)
internal fun str(s: String) = BasicLit.string(s)
internal fun named(n: String, pkg: String? = null, vararg targs: GoType) = GoType.Named(pkg, n, targs.toList())
internal val INT = named("int")
internal val STRING = named("string")
internal fun bin(op: String, l: GoExpr, r: GoExpr) = Binary(op, l, r)
internal fun call(fn: GoExpr, vararg args: GoExpr) = Call(fn, args.toList())
internal fun sel(x: GoExpr, s: String) = Selector(x, s)
internal fun pkgCall(pkg: String, fn: String, vararg args: GoExpr) = call(sel(id(pkg), fn), *args)
internal fun define(name: String, v: GoExpr) = Assign(listOf(id(name)), ":=", listOf(v))
internal fun assign(name: String, v: GoExpr) = Assign(listOf(id(name)), "=", listOf(v))
internal fun exprStmt(e: GoExpr) = ExprStmt(e)
internal fun blk(vararg s: GoStmt) = Block(s.toList())

internal fun mainFile(vararg body: GoStmt, imports: List<GoImport> = emptyList(), decls: List<GoDecl> = emptyList()) =
    GoFile("main", imports, decls + FuncDecl(null, "main", body = Block(body.toList())))

/** Prints [file], asserts gofmt leaves it byte-identical, and returns the text. */
internal fun assertGofmtStable(file: GoFile): String {
    val printed = Printer.print(file)
    assertEquals(Gofmt.format(printed), printed, "printer output is not gofmt-stable")
    return printed
}

/** Wraps [stmts] into `func main` and checks stability; returns the body lines (tab-stripped by one level). */
internal fun stableBody(vararg stmts: GoStmt): String {
    val printed = assertGofmtStable(mainFile(*stmts))
    return printed.substringAfter("func main() {\n").substringBeforeLast("}\n")
}

internal fun stableExpr(e: GoExpr): String {
    val body = stableBody(Assign(listOf(id("_")), "=", listOf(e)))
    return body.trim().removePrefix("_ = ")
}
