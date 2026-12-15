package gokotlin.backend.codegen

import gokotlin.goast.Block
import gokotlin.goast.Call
import gokotlin.goast.Conversion
import gokotlin.goast.ExprStmt
import gokotlin.goast.FuncDecl
import gokotlin.goast.FuncLit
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
import gokotlin.goast.Assign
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
 * func (u *Upper) Write(p []byte) (int, error) {
 *     return rt.TryImpl(func() int { return u.write(rt.Int8s(p)) })
 * }
 * ```
 *
 * The value of the member is `(value, nil)`; an exception that it throws is `(zero, exception)` (`rt.TryImpl`: only a Throwable is Kotlin's, any other panic goes on). A thrown
 * `GoError` is the Go error that it wraps (P-329): the member has no other way to return Go's `io.EOF`, and Go compares it with `==`. A member whose Kotlin signature already is
 * the Go one is the Go method itself ([GoImplements.isDirect]) and needs none.
 */
class GoInterfaces(private val host: ClassHost, private val selfRead: (GoExpr, gokotlin.goast.SourcePos?) -> GoExpr) {
    private fun rt(): Ident = Ident(host.importPkg(Templates.RT))

    /**
     * The wrapper of [f] for the Go method [stub], with the receiver [recv] of type [self]; [kotlinName] is the Go name of the member; null after a diagnostic.
     * [viaSelf]: the wrapper is on the struct of an open class and calls the member through its `self`, so that the override of a subclass runs (P-46).
     */
    fun wrapper(f: IrSimpleFunction, stub: GoStub, recv: String, self: GoType, kotlinName: String, viaSelf: Boolean = false): FuncDecl? {
        val at = host.pos(f)
        val sig = host.signature(f)
        val regular = f.parameters.filter { it.kind == IrParameterKind.Regular }
        if (regular.size != sig.params.size) { host.unsupported(f, "member ${f.name} that implements a Go method (extension receiver)"); return null }
        if (stub.params.any { it.startsWith("!") || it.startsWith("fn:") } || stub.returns.any { it.startsWith("!") || it.startsWith("fn:") }) {
            host.unsupported(f, "member ${f.name} implements the Go method ${stub.name} whose signature has a type that no conversion handles yet (S5-08 follow-up)"); return null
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
        val target: GoExpr = if (viaSelf) selfRead(Ident(recv, at), at) else Ident(recv, at)
        val call = Call(Selector(target, kotlinName, at), args, ellipsis = sig.variadic, pos = at)

        // the values of the member, as Go's types and as the Go expressions that read them from [value]
        val valueTypes = valueTypes(f, stub)
        val goResults = valueTypes.mapIndexed { i, t -> (named(resultNamed.getOrNull(i)) ?: goFrom(f, host.goType(f, t) ?: return null, stub.returns.getOrNull(i).orEmpty())) ?: return null }
        fun converted(v: GoExpr, i: Int): GoExpr = toGo(v, stub.returns.getOrNull(i).orEmpty(), at)
        val results = goResults.map { Param(null, it) } + if (stub.error) listOf(Param(null, GoType.Named(null, "error"))) else emptyList()

        val body = ArrayList<GoStmt>()
        fun fields(tmp: String): List<GoExpr> = valueTypes.indices.map { i -> converted(Selector(Ident(tmp, at), listOf("First", "Second", "Third")[i], at), i) }
        if (stub.error) {
            val lit = when (stub.results) {
                0 -> FuncLit(Signature(), Block(listOf(ExprStmt(call, at)), at), at)
                1 -> FuncLit(Signature(emptyList(), listOf(goResults.map { Param(null, it) }.single())), Block(listOf(Return(listOf(converted(call, 0)), at)), at), at)
                else -> FuncLit(
                    Signature(emptyList(), goResults.map { Param(null, it) }),
                    Block(listOf(Assign(listOf(Ident("_t1", at)), ":=", listOf(call), at), Return(fields("_t1"), at)), at), at,
                )
            }
            // rt.TryImpl, not rt.Try (the @Throws wrapper): a thrown GoError is its Go error (P-329)
            val helper = when (stub.results) { 0 -> "TryImplErr"; 1 -> "TryImpl"; else -> "TryImpl${stub.results}" }
            body += Return(listOf(Call(Selector(rt(), helper, at), listOf(lit), pos = at)), at)
        } else when (stub.results) {
            0 -> body += ExprStmt(call, at)
            1 -> body += Return(listOf(converted(call, 0)), at)
            else -> { body += Assign(listOf(Ident("_t1", at)), ":=", listOf(call), at); body += Return(fields("_t1"), at) }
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
        else -> GoType.Named(null, token)
    }

    /** The Go value [v] (a parameter of the Go method) as the Kotlin member takes it. */
    private fun toKotlin(v: GoExpr, token: String, kotlin: GoType, at: gokotlin.goast.SourcePos?): GoExpr? = when (token) {
        "" -> v
        "bytes" -> Call(Selector(rt(), "Int8s", at), listOf(v), pos = at)
        "error" -> Call(Selector(rt(), "WrapError", at), listOf(v), pos = at)
        "val" -> Call(Selector(rt(), "Ptr", at), listOf(v), pos = at)
        "vals" -> Call(Selector(rt(), "PtrAll", at), listOf(v), pos = at)
        else -> Conversion(kotlin, v, at)
    }

    /** The value [v] that the Kotlin member returned as the Go method returns it. */
    private fun toGo(v: GoExpr, token: String, at: gokotlin.goast.SourcePos?): GoExpr = when (token) {
        "" -> v
        "bytes" -> Call(Selector(rt(), "Bytes", at), listOf(v), pos = at)
        "error" -> Call(Selector(rt(), "ErrorOf", at), listOf(v), pos = at)
        "val" -> Star(v, at)
        "vals" -> Call(Selector(rt(), "DerefAll", at), listOf(v), pos = at)
        else -> Conversion(GoType.Named(null, token), v, at)
    }
}
