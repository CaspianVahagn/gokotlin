package gokotlin.backend.codegen

import gokotlin.goast.Block
import gokotlin.goast.Call
import gokotlin.goast.FuncLit
import gokotlin.goast.GoExpr
import gokotlin.goast.GoType
import gokotlin.goast.Ident
import gokotlin.goast.Param
import gokotlin.goast.Return
import gokotlin.goast.Selector
import gokotlin.goast.Signature
import gokotlin.goast.SourcePos

/**
 * The Go shapes of `@Throws` (P-39, ADR-0030 #5). The exported name of the function is the wrapper `func ParseUser(s string) (int, error)`, which runs the unexported panicking
 * body `parseUser` under `rt.Try` / `rt.TryErr`; a Kotlin call in the same Go package calls the body, one from another package calls the wrapper and throws the same exception
 * again with `rt.Must` / `rt.Check` (they panic with the Throwable itself, so the stack of its origin is kept).
 */
object GoThrows {
    /** The signature of the wrapper: that of the body, with `error` as the last result (the only result of a function without one). */
    fun signature(body: Signature): Signature = body.copy(results = body.results + Param(null, GoType.Named(null, "error")))

    /**
     * The body of the wrapper: `return rt.Try(func() int { return parseUser(s) })`, `return rt.TryErr(func() { parseUser(s) })` for a function without a result. A generic function (P-139) is `func First[T any](xs []T) (T, error) { return rt.Try(func() T { return first[T](xs) }) }`: the wrapper has the type parameter list of the body and passes its type parameters on ([targs]). A `suspend` function (P-42, decision #6) runs under `rt.TryCtx(ctx, ...)` / `rt.TryCtxErr(ctx, ...)`, which turns the CancellationException of a cancelled `ctx` into `ctx.Err()`. [callee] is the
     * function or method that the body is, [body] its signature, [rt] the local name of the package `rt`. No `error` variable is declared, so a success returns the literal `nil`.
     */
    fun wrapperBody(rt: String, callee: GoExpr, body: Signature, at: SourcePos?, suspend: Boolean = false, targs: List<GoType> = emptyList()): Block {
        val call = Call(callee, body.params.map { Ident(it.name!!, at) }, ellipsis = body.variadic, targs = targs, pos = at)
        val noResult = body.results.isEmpty()
        val literal = FuncLit(Signature(emptyList(), body.results), Block(listOf(if (noResult) gokotlin.goast.ExprStmt(call, at) else Return(listOf(call), at)), at), at)
        // P-363: a body with the Go results of a Pair / Triple (ADR-0055 phase 3) has two to four: `rt.Try2(func() (string, int) { return parse(s) })`
        val name = when (body.results.size) { 0 -> "TryErr"; 1 -> "Try"; else -> "Try${body.results.size}" }.let { if (suspend) it.replace("Try", "TryCtx") else it }
        val args = if (suspend) listOf<GoExpr>(Ident(body.params.first().name!!, at), literal) else listOf(literal)
        return Block(listOf(Return(listOf(Call(Selector(Ident(rt, at), name, at), args, pos = at)), at)), at)
    }

    /**
     * The call [call] of a wrapper, from Kotlin code of another Go package: `rt.Must(core.ParseUser(s))`, `rt.Check(core.Run())` when the function has no result. [results]
     * is the number of the body's results: a function with the Go results of a Pair / Triple (P-363) has two to four, `rt.MustValues2(core.Parse(s))` gives them back as
     * they are (the pair, where Kotlin needs one, is made around it as for any call). [suspend] is the signature of the body of a `suspend` function.
     */
    fun rethrow(rt: String, call: GoExpr, results: Int, at: SourcePos?, suspend: Signature? = null): GoExpr {
        val name = when (results) { 0 -> "Check"; 1 -> "Must"; else -> "MustValues$results" }
        if (suspend == null) return Call(Selector(Ident(rt, at), name, at), listOf(call), pos = at)
        // `rt.MustCtx(ctx, func() (int, error) { return core.Fetch(ctx, n) })` (P-42): a cancelled ctx is thrown as its CancellationException again; Go cannot pass `ctx` and both results of a call
        val ctx = (call as Call).args.first()
        val literal = FuncLit(Signature(emptyList(), signature(suspend).results), Block(listOf(Return(listOf(call), at)), at), at)
        return Call(Selector(Ident(rt, at), name.replace("Check", "CheckCtx").replace("Must", "MustCtx"), at), listOf(ctx, literal), pos = at)
    }
}
