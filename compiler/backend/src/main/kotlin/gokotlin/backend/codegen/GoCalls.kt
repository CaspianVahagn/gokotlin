package gokotlin.backend.codegen

import gokotlin.backend.TypeMapper
import gokotlin.goast.Assign
import gokotlin.goast.Call
import gokotlin.goast.CompositeLit
import gokotlin.goast.Conversion
import gokotlin.goast.GoExpr
import gokotlin.goast.GoStmt
import gokotlin.goast.GoType
import gokotlin.goast.Ident
import gokotlin.goast.Selector
import gokotlin.goast.Star
import gokotlin.goast.Unary
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.IrSpreadElement
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.expressions.IrGetValue

/**
 * S5-07: calls of the Go binding stubs (`external` declarations that carry `@gokotlin.GoName`, S5-04, ADR-0009) as Go. The stub says what the Go declaration
 * is ([GoStub]); this class writes the call:
 *
 * - a function `pkg.Name(args)`, a method `x.Name(args)` (a promoted one through its embedded fields, `x.Embedded.Name(args)`), a field `x.Name` (also an
 *   assignment), a package variable or constant `pkg.Name`, `T()` of a struct `&pkg.T{}`, `copy()` `rt.Ptr(*x)`, the call of a named function type `x(args)`;
 * - the results: a Go `error` is the exception of Kotlin, `rt.Check(f())` / `rt.Must(f())` / `rt.Must2` / `rt.Must3` (Go passes the results of one call on as the
 *   arguments of another, so the call stays one expression); the `fResult` twin is `rt.ResultErr` / `rt.ResultOf` ...; several results without an error are
 *   `rt.MakePair(f())` / `rt.MakeTriple(f())`, and `val (a, b) = f()` assigns them directly ([multiValue]);
 * - the conversions that the stub names (`GoName.params` / `returns`): a struct by value is dereferenced / copied, `[]byte` is `rt.Bytes` / `rt.Int8s`, an integer
 *   type that Kotlin has no counterpart for is a Go conversion, an `error` value is `rt.WrapError`.
 */
class GoCalls(private val host: ClassHost) {
    private fun rt(): Ident = Ident(host.importPkg(Templates.RT))

    private fun rtCall(name: String, vararg args: GoExpr, pos: gokotlin.goast.SourcePos?): GoExpr = Call(Selector(rt(), name), args.toList(), pos = pos)

    /** True for a function or accessor of a binding stub. */
    fun handles(f: org.jetbrains.kotlin.ir.declarations.IrFunction): Boolean = GoStub.ofFunction(f) != null

    private fun isGeneric(callee: IrSimpleFunction): Boolean = callee.typeParameters.isNotEmpty() || (callee.parent as? IrClass)?.typeParameters?.isNotEmpty() == true

    /** The Go expression for the call [c] of the stub function or property getter [callee]; null after a diagnostic. */
    fun call(c: IrCall, callee: IrSimpleFunction): GoExpr? {
        val stub = GoStub.ofFunction(callee) ?: run { host.unsupported(c, "call of ${callee.name}: a declaration of a Go binding without its @GoName"); return null }
        if (isGeneric(callee)) { host.unsupported(c, "call of the generic Go declaration ${describe(callee, stub)} (Go type arguments: a follow-up of S5-07)"); return null }
        val property = callee.correspondingPropertySymbol?.owner
        if (property != null) {
            if (property.setter === callee) { host.unsupported(c, "assignment to the Go ${describe(callee, stub)} used as a value"); return null }
            return read(c, callee, stub)
        }
        val p = host.pos(c)
        val receiver = receiver(c, callee) ?: if (callee.dispatchReceiverParameter != null) return null else null
        if (stub.recv == "copy") return rtCall("Ptr", Star(receiver ?: return null, p), pos = p)
        val fn: GoExpr = when {
            stub.recv == "call" -> receiver ?: return null
            receiver != null -> Selector(promoted(receiver, stub, p), stub.name, p)
            else -> Selector(Ident(host.importPkg(stub.pkg), p), stub.name, p)
        }
        val args = arguments(c, callee, stub) ?: return null
        val goCall = Call(fn, args.args, ellipsis = args.ellipsis, pos = p)
        return results(c, callee, stub, goCall)
    }

    /** The assignment `x.Name = v` / `pkg.Name = v` of a Go field or variable; null after a diagnostic. */
    fun write(c: IrCall, callee: IrSimpleFunction): GoStmt? {
        val stub = GoStub.ofFunction(callee) ?: return null
        val p = host.pos(c)
        val target = place(c, callee, stub) ?: return null
        val value = c.arguments.last() ?: run { host.unsupported(c, "assignment without a value"); return null }
        val type = callee.parameters.last().type
        if (TypeMapper.isMutableList(type)) { host.unsupported(c, "assignment to the Go ${describe(callee, stub)} of a MutableList (a Go slice variable is read as the list `&${stub.name}`, not replaced)"); return null }
        val v = convertArgument(host.exprAs(value, type) ?: return null, stub.returns.firstOrNull().orEmpty(), c, stub) ?: return null
        return Assign(listOf(target), "=", listOf(v), p)
    }

    /** `&pkg.T{}`: the zero value of a Go struct (`T()` in Kotlin). */
    fun constructor(c: IrConstructorCall): GoExpr? {
        val cls = c.symbol.owner.parent as IrClass
        val stub = GoStub.of(c.symbol.owner)
        if (stub == null || stub.recv != "zero") { host.unsupported(c, "constructor of ${cls.name} (a Go type without a zero-value constructor)"); return null }
        if (cls.typeParameters.isNotEmpty()) { host.unsupported(c, "the zero value of the generic Go type ${cls.name} (Go type arguments: a follow-up of S5-07)"); return null }
        val type = (host.goType(c, c.type) as? GoType.Pointer)?.elem ?: return null
        return Unary("&", CompositeLit(type, pos = host.pos(c)), host.pos(c))
    }

    /**
     * The Go call of a function with several results and no `error` (or an error that [errored] receives), for `val (a, b) = f()`: its values go straight to the
     * variables. Null when the call is not of that shape (the destructuring then goes through the `Pair` / `Triple`). The call has no conversion.
     */
    fun multiValue(c: IrCall): MultiValue? {
        val callee = c.symbol.owner
        val stub = GoStub.ofFunction(callee) ?: return null
        if (callee.correspondingPropertySymbol != null || isGeneric(callee) || stub.asResult || stub.results !in 2..3) return null
        if (stub.recv == "copy" || stub.returns.any { it.isNotEmpty() }) return null
        val p = host.pos(c)
        val receiver = receiver(c, callee)
        if (callee.dispatchReceiverParameter != null && receiver == null) return null
        val fn: GoExpr = when {
            stub.recv == "call" -> receiver ?: return null
            receiver != null -> Selector(promoted(receiver, stub, p), stub.name, p)
            else -> Selector(Ident(host.importPkg(stub.pkg), p), stub.name, p)
        }
        val args = arguments(c, callee, stub) ?: return null
        return MultiValue(Call(fn, args.args, ellipsis = args.ellipsis, pos = p), stub.results, stub.error)
    }

    /** A Go call that returns [values] values and, when [error], an `error` after them. */
    class MultiValue(val call: Call, val values: Int, val error: Boolean)

    /** `rt.Check(err)`: the statement that throws the `error` held by the variable [name]. */
    fun check(name: String, at: IrElement): GoStmt = gokotlin.goast.ExprStmt(rtCall("Check", Ident(name), pos = host.pos(at)), host.pos(at))

    // ------------------------------------------------------------ pieces

    private fun describe(f: IrSimpleFunction, stub: GoStub): String {
        val cls = (f.parent as? IrClass)?.let { GoStub.of(it)?.name }
        val pkg = GoStub.packageOf(f).orEmpty()
        return (if (cls != null) "$pkg.$cls." else if (pkg.isNotEmpty()) "$pkg." else "") + stub.name
    }

    /** The Go receiver of a member, or null for a function (and after a diagnostic: check [IrSimpleFunction.dispatchReceiverParameter]). */
    private fun receiver(c: IrCall, callee: IrSimpleFunction): GoExpr? {
        val index = callee.parameters.indexOfFirst { it.kind == IrParameterKind.DispatchReceiver }
        if (index < 0) return null
        val r = c.arguments[index] ?: run { host.unsupported(c, "call of ${callee.name} without a receiver"); return null }
        return receiverOf(r)
    }

    /**
     * The Go expression of a receiver. A struct field that is a struct (`r.min.x`) is read as the address of the field, which is what Kotlin's reference is; as the receiver of
     * a selector or a method call Go takes the address itself, so the field is written as it is (`r.Min.X`, not `(&r.Min).X`).
     */
    private fun receiverOf(r: IrExpression): GoExpr? {
        val getter = (r as? IrCall)?.symbol?.owner
        val stub = getter?.let { GoStub.ofFunction(it) }
        if (getter != null && stub != null && getter.correspondingPropertySymbol?.owner?.getter === getter && stub.returns.firstOrNull() == "val" && !isGeneric(getter)) return place(r as IrCall, getter, stub)
        return host.expr(r)
    }

    /** The receiver [x] with the embedded fields that a promoted member comes through (`x.Reader.Read`). */
    private fun promoted(x: GoExpr, stub: GoStub, p: gokotlin.goast.SourcePos?): GoExpr =
        if (stub.via.isEmpty()) x else stub.via.split('.').fold(x) { acc, field -> Selector(acc, field, p) }

    /** The place of a field or variable: `x.Name` or `pkg.Name`. */
    private fun place(c: IrCall, callee: IrSimpleFunction, stub: GoStub): GoExpr? {
        val p = host.pos(c)
        if (isGeneric(callee)) { host.unsupported(c, "the field ${describe(callee, stub)} of a generic Go type (Go type arguments: a follow-up of S5-07)"); return null }
        val receiver = receiver(c, callee)
        if (callee.dispatchReceiverParameter != null) return Selector(promoted(receiver ?: return null, stub, p), stub.name, p)
        return Selector(Ident(host.importPkg(stub.pkg), p), stub.name, p)
    }

    /** `x.Name` / `pkg.Name`; a `MutableList` or a struct held by value is the address of the place, so that a change through it is a change of the Go value. */
    private fun read(c: IrCall, callee: IrSimpleFunction, stub: GoStub): GoExpr? {
        val p = host.pos(c)
        val place = place(c, callee, stub) ?: return null
        val token = stub.returns.firstOrNull().orEmpty()
        if (TypeMapper.isMutableList(callee.returnType)) return Unary("&", place, p)
        return when (token) {
            "val" -> Unary("&", place, p)
            else -> convertResult(place, token, c.type, c, stub)
        }
    }

    /** The Go arguments of [c]: the conversions of the stub applied, a vararg as a Go variadic. */
    private fun arguments(c: IrCall, callee: IrSimpleFunction, stub: GoStub): GoArgs? {
        val args = ArrayList<GoExpr>()
        var ellipsis = false
        var position = 0
        for ((i, param) in callee.parameters.withIndex()) {
            if (param.kind != IrParameterKind.Regular) continue
            val token = stub.params.getOrNull(position++).orEmpty()
            val a = c.arguments.getOrNull(i)
            if (param.varargElementType == null) {
                if (a == null) { host.unsupported(c, "call of ${callee.name} without an argument for '${param.name}'"); return null }
                args += aliasConverted(convertArgument(host.exprAs(a, param.type) ?: return null, token, c, stub) ?: return null, a, param.type, token, c)
                continue
            }
            if (a == null) continue // no element: an empty Go variadic
            if (a !is IrVararg) { host.unsupported(c, "vararg argument of ${callee.name}"); return null }
            val parts = a.elements.map { if (it is IrSpreadElement) it.expression to true else (it as IrExpression) to false }
            if (parts.any { it.second }) {
                if (parts.size != 1 || token.isNotEmpty()) { host.unsupported(c, "a spread argument mixed with others, or of a type that needs a conversion, in the call of the Go function ${callee.name}"); return null }
                args += host.expr(parts[0].first) ?: return null
                ellipsis = true
            } else for ((e, _) in parts) args += convertArgument(host.expr(e) ?: return null, token, c, stub) ?: return null
        }
        return GoArgs(args, ellipsis)
    }

    /**
     * Q186: a Kotlin value whose declared type is the alias of a named Go map / slice / func type (`val h: H`, `gin.H`) that is passed where the Go parameter is not that
     * type (an `any`) is converted to the named Go type, `gin.H(h)`, so that the Go side methods (`MarshalXML`, `MarshalJSON`) are found. The type of the argument has the
     * alias as its abbreviation (or the variable it reads does).
     */
    private fun aliasConverted(go: GoExpr, arg: IrExpression, paramType: IrType, token: String, at: IrElement): GoExpr {
        if (token.isNotEmpty() || goAlias(paramType) != null) return go
        val alias = goAlias(arg.type) ?: ((arg as? IrGetValue)?.symbol?.owner as? IrValueDeclaration)?.type?.let { goAlias(it) } ?: return go
        return Conversion(GoType.Named(host.importPkg(alias.pkg), alias.name), go, host.pos(at))
    }

    /** The Go type that the type annotation `@GoNamedType` of [t] names (the expansion of a stub alias such as `gin.H`), or null. */
    private fun goAlias(t: IrType): GoNamed? {
        val ann = t.annotations.firstOrNull { it.type.classFqName?.asString() == "gokotlin.GoNamedType" } ?: return null
        val callee = ann.symbol.owner
        fun str(name: String) = callee.parameters.indexOfFirst { it.name.asString() == name }.takeIf { it >= 0 }?.let { (ann.arguments.getOrNull(it) as? IrConst)?.value as? String }.orEmpty()
        return GoNamed(str("pkg"), str("name")).takeIf { it.pkg.isNotEmpty() && it.name.isNotEmpty() }
    }

    private class GoNamed(val pkg: String, val name: String)

    private fun convertArgument(arg: GoExpr, token: String, at: IrElement, stub: GoStub): GoExpr? = when (token) {
        "" -> arg
        // `errors.Is(e, io.eof)`: the `error` that Go gave is the Go value again, not the wrapper of the wrapper
        "error" -> unwrapped(arg) ?: rtCall("ErrorOf", arg, pos = host.pos(at))
        // `*rt.Ptr(x)` is `x`: a struct that a call returned is passed on by value
        "val" -> ((arg as? Call)?.takeIf { (it.fn as? Selector)?.sel == "Ptr" && it.args.size == 1 && (((it.fn as Selector).x as? Ident)?.name == rt().name) }?.args?.single()) ?: Star(arg, host.pos(at))
        "bytes" -> bytesOf(arg, host.pos(at))
        "!" -> { host.unsupported(at, "call of the Go ${stub.name}: a parameter type that has no conversion to Kotlin yet (the bind data is in the stub; S5-07 follow-up)"); null }
        else -> Conversion(GoType.Named(null, token), arg, host.pos(at))
    }

    /** The Go `[]byte` of the Kotlin bytes [arg]: `[]byte(s)` for `s.encodeToByteArray()`, `x` for `rt.Int8s(x)` (a result that goes straight into a parameter), else `rt.Bytes(arg)`. */
    private fun bytesOf(arg: GoExpr, p: gokotlin.goast.SourcePos?): GoExpr {
        val call = arg as? Call
        val sel = (call?.fn as? Selector)?.takeIf { (it.x as? Ident)?.name == rt().name }?.sel
        return when {
            call != null && call.args.size == 1 && sel == "EncodeToByteArray" -> Conversion(GoType.Slice(GoType.Named(null, "byte")), call.args.single(), p)
            call != null && call.args.size == 1 && sel == "Int8s" -> call.args.single()
            else -> rtCall("Bytes", arg, pos = p)
        }
    }

    /** [arg] is `rt.WrapError(x)`, a Go error value read: the `x`. */
    private fun unwrapped(arg: GoExpr): GoExpr? = (arg as? Call)?.takeIf { (it.fn as? Selector)?.sel == "WrapError" && it.args.size == 1 && (((it.fn as Selector).x as? Ident)?.name == rt().name) }?.args?.single()

    private fun convertResult(value: GoExpr, token: String, kotlinType: IrType, at: IrElement, stub: GoStub): GoExpr? = when (token) {
        "" -> value
        "val" -> rtCall("Ptr", value, pos = host.pos(at))
        "bytes" -> rtCall("Int8s", value, pos = host.pos(at))
        "error" -> rtCall("WrapError", value, pos = host.pos(at))
        "!" -> { host.unsupported(at, "call of the Go ${stub.name}: a result type that has no conversion to Kotlin yet (the bind data is in the stub; S5-07 follow-up)"); null }
        else -> host.goType(at, kotlinType)?.let { Conversion(it, value, host.pos(at)) }
    }

    /** The call [goCall] with its results as Kotlin has them: the `error` thrown (or returned as a `Result`), several values a `Pair` / `Triple`, conversions. */
    private fun results(c: IrCall, callee: IrSimpleFunction, stub: GoStub, goCall: Call): GoExpr? {
        val p = host.pos(c)
        val n = stub.results
        val conv = stub.returns
        if (n >= 2 && conv.any { it.isNotEmpty() }) {
            host.unsupported(c, "call of the Go ${stub.name} with several results that need a conversion (S5-07 follow-up)"); return null
        }
        if (stub.asResult) {
            val token = conv.firstOrNull().orEmpty()
            val helper = when {
                n == 0 -> "ResultErr"
                n == 1 -> when (token) { "" -> "ResultOf"; "bytes" -> "ResultOfBytes"; "val" -> "ResultOfPtr"; else -> { host.unsupported(c, "fResult of the Go ${stub.name} with the result conversion '$token' (S5-07 follow-up)"); return null } }
                else -> "ResultOf$n"
            }
            return rtCall(helper, goCall, pos = p)
        }
        if (stub.error) {
            val value = when (n) { 0 -> rtCall("Check", goCall, pos = p); 1 -> rtCall("Must", goCall, pos = p); else -> rtCall("Must$n", goCall, pos = p) }
            return if (n == 1) convertResult(value, conv.firstOrNull().orEmpty(), c.type, c, stub) else value
        }
        return when (n) {
            0 -> goCall
            1 -> convertResult(goCall, conv.firstOrNull().orEmpty(), c.type, c, stub)
            2 -> rtCall("MakePair", goCall, pos = p)
            else -> rtCall("MakeTriple", goCall, pos = p)
        }
    }
}
