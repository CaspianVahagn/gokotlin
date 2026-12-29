package gokotlin.backend.codegen

import gokotlin.goast.Block
import gokotlin.goast.Call
import gokotlin.goast.Conversion
import gokotlin.goast.ExprStmt
import gokotlin.goast.FuncDecl
import gokotlin.goast.Defer
import gokotlin.goast.GoExpr
import gokotlin.goast.GoStmt
import gokotlin.goast.GoType
import gokotlin.goast.Ident
import gokotlin.goast.Param
import gokotlin.goast.Receiver
import gokotlin.goast.Return
import gokotlin.goast.Selector
import gokotlin.goast.Signature
import gokotlin.goast.Star
import gokotlin.goast.Unary
import gokotlin.goast.Assign
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection

/**
 * S5-08: the Go method of a Kotlin member that implements a method of a Go interface. The member keeps its Kotlin form (`override fun write(p: List<Byte>): Int`,
 * the unexported method `write`, which Kotlin code calls); the method that Go calls has the exact name and signature of the interface:
 *
 * ```go
 * func (u *Upper) Write(p []byte) (_r1 int, err error) {
 *     defer rt.CatchGo(&err)
 *     return u.write(rt.Int8s(p)), nil
 * }
 * ```
 *
 * The value of the member is `(value, nil)`; an exception that it throws is `(zero, exception)` (`rt.CatchGo`, the deferred function itself, P-373: only a Throwable is Kotlin's, any other panic goes on). A thrown
 * `GoError` is the Go error that it wraps (P-329): the member has no other way to return Go's `io.EOF`, and Go compares it with `==`. A member whose Kotlin signature already is
 * the Go one is the Go method itself ([GoImplements.isDirect]) and needs none.
 */
class GoInterfaces(private val host: ClassHost, private val selfRead: (IrClass, GoExpr, gokotlin.goast.SourcePos?) -> GoExpr) {
    private fun rt(): Ident = Ident(host.importPkg(Templates.RT))

    /**
     * The wrapper of [f] for the Go method [stub], with the receiver [recv] of type [self]; [kotlinName] is the Go name of the member; null after a diagnostic.
     * [viaSelf]: the open class on whose struct the wrapper is, which calls the member through its `self`, so that the override of a subclass runs (P-46).
     * [delegate]: P-584, the Go value that the generated member of `class Twice(r: Reader) : Reader by r` forwards to. The Go method forwards to it as well, without the exception
     * and the conversions between: `return t.R.Read(p)` gives Go every result of the delegate as it is (`(3, io.EOF)`).
     */
    fun wrapper(f: IrSimpleFunction, stub: GoStub, recv: String, self: GoType, kotlinName: String, viaSelf: IrClass? = null, delegate: GoExpr? = null): FuncDecl? {
        val at = host.pos(f)
        val sig = host.signature(f)
        val regular = f.parameters.filter { it.kind == IrParameterKind.Regular }
        if (regular.size != sig.params.size) { host.unsupported(f, "member ${f.name} that implements a Go method (extension receiver)"); return null }
        if ((stub.params + stub.returns).any { it.startsWith("!") || it.startsWith("fn:") || it.startsWith("fns:") || it == "errors" || it.startsWith(PTR) }) {
            host.unsupported(f, "member ${f.name} implements the Go method ${stub.name} whose signature has a type that no conversion handles yet"); return null
        }
        if (sig.variadic && stub.params.lastOrNull().orEmpty().isNotEmpty()) { host.unsupported(f, "variadic Go method ${stub.name} with a conversion of its parameters"); return null }
        // P-104: a defined Go type in the signature of the interface method (`tea.Cmd`) is written as that type, the member keeps the plain Kotlin one
        val m = GoImplements.stubFunction(f)
        val paramTypes = m?.parameters?.filter { it.kind == IrParameterKind.Regular }?.map { it.type }.orEmpty()
        val resultNamed = if (m == null) emptyList() else GoImplements.resultTypes(m, stub)
        val params = ArrayList<Param>()
        val args = ArrayList<GoExpr>()
        for ((i, p) in sig.params.withIndex()) {
            val token = stub.params.getOrNull(i).orEmpty()
            val name = p.name ?: "p$i"
            params += Param(name, (named(paramTypes.getOrNull(i)) ?: goFrom(f, p.type, token)) ?: return null)
            args += toKotlin(Ident(name, at), token, p.type, at) ?: return null
        }
        val target: GoExpr = if (viaSelf != null) selfRead(viaSelf, Ident(recv, at), at) else Ident(recv, at)
        val call = Call(Selector(target, kotlinName, at), args, ellipsis = sig.variadic, pos = at)

        // the values of the member, as Go's types and as the Go expressions that read them from [value]
        val valueTypes = valueTypes(f, stub)
        val goResults = valueTypes.mapIndexed { i, t -> (named(resultNamed.getOrNull(i)) ?: goFrom(f, host.goType(f, t) ?: return null, stub.returns.getOrNull(i).orEmpty())) ?: return null }
        if (delegate != null) {
            val forward = Call(Selector(delegate, stub.name, at), params.map { Ident(it.name!!, at) }, ellipsis = sig.variadic, pos = at)
            val results = (if (stub.error) goResults + GoType.Named(null, "error") else goResults).map { Param(null, it) }
            return FuncDecl(Receiver(recv, self), stub.name, sig = Signature(params, results, sig.variadic), body = Block(listOf(if (results.isEmpty()) ExprStmt(forward, at) else Return(listOf(forward), at)), at), pos = at)
        }
        fun converted(v: GoExpr, i: Int): GoExpr = toGo(v, stub.returns.getOrNull(i).orEmpty(), at)
        // P-373: a member that may throw is the method with named results and `defer rt.CatchGo(&err)`, the deferred function itself (open-coded, no closure, no generic frame)
        val errName = if (params.any { it.name == "err" }) "_err" else "err"
        val results = if (stub.error) goResults.mapIndexed { i, t -> Param("_r${i + 1}", t) } + Param(errName, GoType.Named(null, "error"))
            else goResults.map { Param(null, it) }

        val body = ArrayList<GoStmt>()
        // P-375 (Q868): the twin of a Go method with several values has the Go results of the components (PairResults), the Go method passes them on; the
        // member of a Kotlin root that keeps the pair (no twin form) is read through the pair
        val twinResults = stub.results >= 2 && gokotlin.backend.PairResults.of(f) != null
        fun values(): List<GoExpr> {
            if (!twinResults) {
                body += Assign(listOf(Ident("_t1", at)), ":=", listOf(call), at)
                return valueTypes.indices.map { i -> converted(Selector(Ident("_t1", at), listOf("First", "Second", "Third")[i], at), i) }
            }
            val temps = valueTypes.indices.map { i -> Ident("_t${i + 1}", at) }
            body += Assign(temps, ":=", listOf(call), at)
            return temps.mapIndexed { i, t -> converted(t, i) }
        }
        if (stub.error) {
            body += Defer(Call(Selector(rt(), "CatchGo", at), listOf(Unary("&", Ident(errName, at), at)), pos = at), at)
            val nil = Ident("nil", at)
            when (stub.results) {
                0 -> { body += ExprStmt(call, at); body += Return(listOf(nil), at) }
                1 -> body += Return(listOf(converted(call, 0), nil), at)
                else -> body += Return(values() + nil, at)
            }
        } else when (stub.results) {
            0 -> body += ExprStmt(call, at)
            1 -> body += Return(listOf(converted(call, 0)), at)
            // the twin's results are the Go method's when no value needs a conversion: `return m.Update_(msg)`
            else -> if (twinResults && stub.returns.all { it.isEmpty() }) body += Return(listOf(call), at) else body += Return(values(), at)
        }
        return FuncDecl(Receiver(recv, self), stub.name, sig = Signature(params, results, sig.variadic), body = Block(body, at), pos = at)
    }

    /** P-113: the Go signature of [f], a [GoImplements.directMulti] member: the parameters and the results of the Go method (`(tea.Model, tea.Cmd)`). */
    fun directSignature(f: IrSimpleFunction, stub: GoStub): Signature? {
        val sig = host.signature(f)
        val m = GoImplements.stubFunction(f)
        val paramTypes = m?.parameters?.filter { it.kind == IrParameterKind.Regular }?.map { it.type }.orEmpty()
        val resultNamed = if (m == null) emptyList() else GoImplements.resultTypes(m, stub)
        val params = sig.params.mapIndexed { i, p -> Param(p.name ?: "p$i", named(paramTypes.getOrNull(i)) ?: p.type) }
        val results = valueTypes(f, stub).mapIndexed { i, t -> Param(null, named(resultNamed.getOrNull(i)) ?: host.goType(f, t) ?: return null) }
        return Signature(params, results, sig.variadic)
    }

    /** The defined Go type (`tea.Cmd`) that the interface method's Kotlin type [t] stands for, or null. */
    private fun named(t: IrType?): GoType? = t?.let { GoImplements.namedType(it) }?.let { GoType.Named(host.importPkg(it.pkg, it.pkgName.ifEmpty { null }), it.name) }

    /** The Kotlin types of the values of the Go method: the result of the member, or the arguments of its `Pair` / `Triple`. */
    private fun valueTypes(f: IrSimpleFunction, stub: GoStub): List<IrType> = when (stub.results) {
        0 -> emptyList()
        1 -> listOf(f.returnType)
        else -> (f.returnType as? IrSimpleType)?.arguments?.mapNotNull { (it as? IrTypeProjection)?.type }.orEmpty()
    }

    /** The Go type of a parameter or result that Kotlin holds as the Go type [mapped] and Go as the conversion [token] says. */
    private fun goFrom(at: org.jetbrains.kotlin.ir.IrElement, mapped: GoType, token: String): GoType? = when (token) {
        "" -> mapped
        "bytes" -> GoType.Slice(GoType.Named(null, "byte"))
        "error" -> GoType.Named(null, "error")
        "val" -> (mapped as? GoType.Pointer)?.elem ?: run { host.unsupported(at, "a Go struct passed by value that Kotlin does not hold as a pointer"); null }
        "vals" -> ((mapped as? GoType.Slice)?.elem as? GoType.Pointer)?.elem?.let { GoType.Slice(it) } ?: run { host.unsupported(at, "a list of Go structs by value that Kotlin does not hold as pointers"); null }
        "mapvals" -> (mapped as? GoType.Map)?.let { m -> (m.value as? GoType.Pointer)?.elem?.let { GoType.Map(m.key, it) } } ?: run { host.unsupported(at, "a map of Go structs by value that Kotlin does not hold as pointers"); null }
        else -> if (token.startsWith("nums:")) (mapped as? GoType.Slice)?.let { GoType.Slice(GoType.Named(null, token.removePrefix("nums:"))) } else GoType.Named(null, token)
    }

    /** The Go value [v] (a parameter of the Go method) as the Kotlin member takes it. */
    private fun toKotlin(v: GoExpr, token: String, kotlin: GoType, at: gokotlin.goast.SourcePos?): GoExpr? = when (token) {
        "" -> v
        "bytes" -> Call(Selector(rt(), "Int8s", at), listOf(v), pos = at)
        "error" -> Call(Selector(rt(), "WrapError", at), listOf(v), pos = at)
        "val" -> Call(Selector(rt(), "Ptr", at), listOf(v), pos = at)
        "vals" -> Call(Selector(rt(), "PtrAll", at), listOf(v), pos = at)
        "mapvals" -> Call(Selector(rt(), "PtrValues", at), listOf(v), pos = at)
        else -> if (token.startsWith("nums:")) Call(Selector(rt(), "ConvertNums", at), listOf(v), targs = listOf((kotlin as? GoType.Slice)?.elem ?: return null), pos = at) else Conversion(kotlin, v, at)
    }

    /** The value [v] that the Kotlin member returned as the Go method returns it. */
    private fun toGo(v: GoExpr, token: String, at: gokotlin.goast.SourcePos?): GoExpr = when (token) {
        "" -> v
        "bytes" -> Call(Selector(rt(), "Bytes", at), listOf(v), pos = at)
        "error" -> Call(Selector(rt(), "ErrorOf", at), listOf(v), pos = at)
        "val" -> Star(v, at)
        "vals" -> Call(Selector(rt(), "DerefAll", at), listOf(v), pos = at)
        "mapvals" -> Call(Selector(rt(), "DerefValues", at), listOf(v), pos = at)
        else -> if (token.startsWith("nums:")) Call(Selector(rt(), "ConvertNums", at), listOf(v), targs = listOf(GoType.Named(null, token.removePrefix("nums:"))), pos = at) else Conversion(GoType.Named(null, token), v, at)
    }
}
