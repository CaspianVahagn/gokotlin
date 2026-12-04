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
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.util.substitute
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
        val targs = goTypeArguments(c, callee, stub) ?: return null
        val property = callee.correspondingPropertySymbol?.owner
        if (property != null) {
            if (property.setter === callee) { host.unsupported(c, "assignment to the Go ${describe(callee, stub)} used as a value"); return null }
            return read(c, callee, stub)
        }
        val p = host.pos(c)
        val receiver = receiver(c, callee) ?: if (callee.dispatchReceiverParameter != null) return null else null
        if (stub.recv == "convert" || stub.recv == "operator") return integerMember(c, callee, stub, receiver ?: return null)
        if (stub.recv == "copy") return rtCall("Ptr", Star(receiver ?: return null, p), pos = p)
        val fn: GoExpr = when {
            stub.recv == "call" -> receiver ?: return null
            receiver != null -> Selector(promoted(receiver, stub, p), stub.name, p)
            else -> Selector(Ident(host.importPkg(stub.pkg), p), stub.name, p)
        }
        val args = arguments(c, callee, stub) ?: return null
        val goCall = Call(fn, args.args, ellipsis = args.ellipsis, targs = targs, pos = p)
        return results(c, callee, stub, goCall)
    }

    /**
     * The explicit type arguments of the call of a generic Go function (`sync.OnceValue[int](f)`, P-19, Q159): the Go types of the Kotlin type arguments, in the order of the Go
     * type parameters (the stub declares them in that order). The members of a generic Go type have none (the receiver's type decides). A type argument that is a class
     * (a pointer in Kotlin, a struct by value in Go: `atomic.Pointer[Config]` against `*Config`) is reported, not guessed.
     */
    private fun goTypeArguments(c: IrCall, callee: IrSimpleFunction, stub: GoStub): List<GoType>? {
        if (callee.typeParameters.isEmpty()) return emptyList()
        val out = ArrayList<GoType>()
        for ((i, tp) in callee.typeParameters.withIndex()) {
            val t = c.typeArguments.getOrNull(i) ?: run { host.unsupported(c, "call of the generic Go declaration ${describe(callee, stub)} without the type argument ${tp.name}"); return null }
            val go = host.goType(c, t) ?: return null
            if (go is GoType.Pointer && TypeMapper.classOf(t) != null) {
                host.unsupported(c, "the type argument ${TypeMapper.describe(t)} of the generic Go declaration ${describe(callee, stub)}: a class is a pointer in Kotlin and a struct by value in Go, so the instantiation would differ (use a Go type that is not a struct: a number, String, Boolean, an interface; Q159)"); return null
            }
            out += go
        }
        return out
    }

    /** The assignment `x.Name = v` / `pkg.Name = v` of a Go field or variable; null after a diagnostic. */
    fun write(c: IrCall, callee: IrSimpleFunction): GoStmt? {
        val stub = GoStub.ofFunction(callee) ?: return null
        val p = host.pos(c)
        val target = place(c, callee, stub) ?: return null
        val value = c.arguments.last() ?: run { host.unsupported(c, "assignment without a value"); return null }
        val type = callee.parameters.last().type
        val given = host.exprAs(value, type) ?: return null
        // P-65: a `MutableList` is the pointer `*[]T`, the field is the slice itself: the slice is stored (`cmd.Env = *l`). Go and Kotlin hold the same elements from then on, but not the same
        // length: an `add` to the list that happens later is not seen by the field (docs/dialect.md, Calling Go)
        val slice = if (TypeMapper.isMutableList(type)) ((given as? Unary)?.takeIf { it.op == "&" }?.x ?: Star(given, p)) else given
        val v = convertArgument(slice, stub.returns.firstOrNull().orEmpty(), c, stub, type) ?: return null
        return Assign(listOf(target), "=", listOf(v), p)
    }

    /**
     * P-64: the members that the stub of a named Go integer type adds. `x.toInt()` / `x.toLong()` is the Go conversion `int(x)` / `int64(x)`; `a + b`, `a - b` are Go's own, and so are
     * `a * n`, `a / n` where a number that is no literal is converted to the type first (`time.Second * time.Duration(n)`, Go does not multiply a `Duration` by an `int`).
     */
    private fun integerMember(c: IrCall, callee: IrSimpleFunction, stub: GoStub, receiver: GoExpr): GoExpr? {
        val p = host.pos(c)
        if (stub.recv == "convert") return Conversion(host.goType(c, c.type) ?: return null, receiver, p)
        val argIndex = callee.parameters.indexOfFirst { it.kind == IrParameterKind.Regular }
        val arg = c.arguments[argIndex] ?: run { host.unsupported(c, "call of ${callee.name} without an argument"); return null }
        val rhs = host.expr(arg) ?: return null
        val own = callee.parameters[argIndex].type.let { TypeMapper.classOf(it) != null }
        val converted = if (own || arg is IrConst) rhs else (callee.parent as? IrClass)?.let { GoStub.of(it) }?.let { Conversion(GoType.Named(host.importPkg(it.pkg), it.name), rhs, p) } ?: rhs
        return gokotlin.goast.Binary(stub.name, receiver, converted, p)
    }

    /** `&pkg.T{}`: the zero value of a Go struct (`T()` in Kotlin). */
    fun constructor(c: IrConstructorCall): GoExpr? {
        val cls = c.symbol.owner.parent as IrClass
        val stub = GoStub.of(c.symbol.owner)
        // P-64: `FileMode(0b110100100)` is the Go conversion `os.FileMode(420)`
        if (stub != null && stub.recv == "convert") {
            val named = GoStub.of(cls) ?: run { host.unsupported(c, "constructor of ${cls.name}: a class without its @GoName"); return null }
            val arg = c.arguments.firstOrNull() ?: run { host.unsupported(c, "constructor of ${cls.name} without a value"); return null }
            return Conversion(GoType.Named(host.importPkg(named.pkg), named.name), host.expr(arg) ?: return null, host.pos(c))
        }
        if (stub == null || stub.recv != "zero") { host.unsupported(c, "constructor of ${cls.name} (a Go type without a zero-value constructor)"); return null }
        for (t in (c.type as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.arguments.orEmpty()) {
            val arg = (t as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type ?: run { host.unsupported(c, "the zero value of the generic Go type ${cls.name} with a star projection"); return null }
            if (TypeMapper.classOf(arg) != null) {
                host.unsupported(c, "the type argument ${TypeMapper.describe(arg)} of the generic Go type ${cls.name}: a class is a pointer in Kotlin and a struct by value in Go, so the instantiation would differ (use a Go type that is not a struct: a number, String, Boolean, an interface; Q159)"); return null
            }
        }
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

    /** The type arguments of the call [c] of a generic function, and of the generic class of the receiver of a member (`Pointer<String>.store`): the declared parameter types mention them. */
    private fun substitution(c: IrCall, callee: IrSimpleFunction): Map<org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol, IrType> {
        val map = HashMap<org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol, IrType>() // lookups only
        for ((i, tp) in callee.typeParameters.withIndex()) c.typeArguments.getOrNull(i)?.let { map[tp.symbol] = it }
        val owner = callee.parent as? IrClass
        val receiver = callee.parameters.indexOfFirst { it.kind == IrParameterKind.DispatchReceiver }
        if (owner != null && owner.typeParameters.isNotEmpty() && receiver >= 0) {
            val t = c.arguments.getOrNull(receiver)?.type as? org.jetbrains.kotlin.ir.types.IrSimpleType
            if (t != null) for ((i, tp) in owner.typeParameters.withIndex()) (t.arguments.getOrNull(i) as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type?.let { map[tp.symbol] = it }
        }
        return map
    }

    /** The Go arguments of [c]: the conversions of the stub applied, a vararg as a Go variadic. */
    private fun arguments(c: IrCall, callee: IrSimpleFunction, stub: GoStub): GoArgs? {
        val subst = substitution(c, callee)
        val args = ArrayList<GoExpr>()
        var ellipsis = false
        var position = 0
        for ((i, param) in callee.parameters.withIndex()) {
            if (param.kind != IrParameterKind.Regular) continue
            val token = stub.params.getOrNull(position++).orEmpty()
            val a = c.arguments.getOrNull(i)
            if (param.varargElementType == null) {
                if (a == null) { host.unsupported(c, "call of ${callee.name} without an argument for '${param.name}'"); return null }
                val type = if (subst.isEmpty()) param.type else param.type.substitute(subst)
                args += aliasConverted(convertArgument(host.exprAs(a, type) ?: return null, token, c, stub, type) ?: return null, a, type, token, c)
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

    private fun convertArgument(arg: GoExpr, token: String, at: IrElement, stub: GoStub, kotlinType: IrType? = null): GoExpr? = when {
        token.startsWith("fn:") -> funcWrapper(arg, token, kotlinType, at, stub)
        else -> convertPlainArgument(arg, token, at, stub)
    }

    /**
     * P-65: a Kotlin lambda (or function value) where Go takes a function whose signature Kotlin's function type does not have: the parameters that Go passes (`error`, `[]byte`) become
     * the Kotlin values and the result becomes an `error` again. The token `fn:<params>><result>` is [funcConv][gokotlin.driver.stubgen.TypeMapper]'s of the stub.
     *
     * ```go
     * client.CheckRedirect = func(p0 *http.Request, p1 []*http.Request) error { return rt.ErrorOf(<lambda>(p0, p1)) }
     * ```
     * A lambda that is written at the place is called in the wrapper as it is; a function value of another shape is evaluated once, and a null one stays `nil`.
     */
    private fun funcWrapper(arg: GoExpr, token: String, kotlinType: IrType?, at: IrElement, stub: GoStub): GoExpr? {
        val p = host.pos(at)
        val ft = kotlinType as? org.jetbrains.kotlin.ir.types.IrSimpleType
        val types = ft?.arguments?.map { (it as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type }
        if (ft == null || types == null || types.isEmpty() || types.any { it == null }) { host.unsupported(at, "call of the Go ${stub.name}: a function value of this type has no conversion to Go yet"); return null }
        val kotlinParams = types.dropLast(1).map { it!! }
        val kotlinResult = types.last()!!
        val unit = kotlinResult.isUnit()
        val tokens = token.removePrefix("fn:").substringBefore('>').let { if (kotlinParams.isEmpty()) emptyList() else it.split(';') }
        val resultToken = token.substringAfter('>')
        if (tokens.size != kotlinParams.size) { host.unsupported(at, "call of the Go ${stub.name}: the Kotlin function type does not match the Go function type"); return null }
        val goParams = ArrayList<gokotlin.goast.Param>()
        val values = ArrayList<GoExpr>()
        for ((i, kt) in kotlinParams.withIndex()) {
            val name = "p$i"
            val goType = when (tokens[i]) {
                "" -> host.goType(at, kt) ?: return null
                "error" -> GoType.Named(null, "error")
                "bytes" -> GoType.Slice(GoType.Named(null, "byte"))
                else -> { host.unsupported(at, "call of the Go ${stub.name}: a function parameter that has no conversion yet"); return null }
            }
            goParams += gokotlin.goast.Param(name, goType)
            values += when (tokens[i]) { "error" -> rtCall("WrapError", Ident(name, p), pos = p); "bytes" -> rtCall("Int8s", Ident(name, p), pos = p); else -> Ident(name, p) }
        }
        val resultType: GoType? = when {
            unit -> null
            resultToken == "error" -> GoType.Named(null, "error")
            resultToken.isEmpty() -> host.goType(at, kotlinResult) ?: return null
            else -> { host.unsupported(at, "call of the Go ${stub.name}: a function result that has no conversion yet"); return null }
        }
        val kotlinSig = gokotlin.goast.Signature(kotlinParams.map { gokotlin.goast.Param(null, host.goType(at, it) ?: return null) }, if (unit) emptyList() else listOf(gokotlin.goast.Param(null, host.goType(at, kotlinResult) ?: return null)))
        fun wrapper(f: GoExpr): GoExpr {
            val call = Call(f, values, pos = p)
            val body = if (resultType == null) gokotlin.goast.ExprStmt(call, p) else gokotlin.goast.Return(listOf(if (resultToken == "error") rtCall("ErrorOf", call, pos = p) else call), p)
            return gokotlin.goast.FuncLit(gokotlin.goast.Signature(goParams, resultType?.let { listOf(gokotlin.goast.Param(null, it)) } ?: emptyList()), gokotlin.goast.Block(listOf(body), p), p)
        }
        val nullable = ft.isMarkedNullable()
        return when {
            arg is Ident && arg.name == "nil" -> arg
            arg is gokotlin.goast.FuncLit -> wrapper(arg)
            arg is Ident && !nullable -> wrapper(arg)
            else -> {
                val f = "f"
                val goSig = (wrapper(Ident(f, p)) as gokotlin.goast.FuncLit).sig
                val stmts = ArrayList<GoStmt>()
                if (nullable) stmts += gokotlin.goast.If(null, gokotlin.goast.Binary("==", Ident(f, p), Ident("nil", p), p), gokotlin.goast.Block(listOf(gokotlin.goast.Return(listOf(Ident("nil", p)), p)), p), null, p)
                stmts += gokotlin.goast.Return(listOf(wrapper(Ident(f, p))), p)
                Call(gokotlin.goast.FuncLit(gokotlin.goast.Signature(listOf(gokotlin.goast.Param(f, GoType.Func(kotlinSig))), listOf(gokotlin.goast.Param(null, GoType.Func(goSig)))), gokotlin.goast.Block(stmts, p), p), listOf(arg), pos = p)
            }
        }
    }

    private fun convertPlainArgument(arg: GoExpr, token: String, at: IrElement, stub: GoStub): GoExpr? = when (token) {
        "" -> arg
        // `errors.Is(e, io.eof)`: the `error` that Go gave is the Go value again, not the wrapper of the wrapper
        "error" -> unwrapped(arg) ?: rtCall("ErrorOf", arg, pos = host.pos(at))
        // `*rt.Ptr(x)` is `x`: a struct that a call returned is passed on by value
        "val" -> ((arg as? Call)?.takeIf { (it.fn as? Selector)?.sel == "Ptr" && it.args.size == 1 && (((it.fn as Selector).x as? Ident)?.name == rt().name) }?.args?.single()) ?: Star(arg, host.pos(at))
        "bytes" -> bytesOf(arg, host.pos(at))
        "bytes2" -> rtCall("BytesList", arg, pos = host.pos(at))
        "!" -> { host.unsupported(at, "call of the Go ${stub.name}: a parameter type that has no conversion to Kotlin yet (the bind data is in the stub; S5-07 follow-up)"); null }
        else -> Conversion(GoType.Named(null, token), arg, host.pos(at))
    }

    /** The Go `[]byte` of the Kotlin bytes [arg]: `[]byte(s)` for `s.encodeToByteArray()`, `x` for `rt.Int8s(x)` (a result that goes straight into a parameter), else `rt.Bytes(arg)`. */
    private fun bytesOf(arg: GoExpr, p: gokotlin.goast.SourcePos?): GoExpr {
        if ((arg as? Ident)?.name == "nil") return arg // `h.sum(null)`: Go's nil slice (P-68)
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
        "bytes2" -> rtCall("Int8sList", value, pos = host.pos(at))
        "error" -> rtCall("WrapError", value, pos = host.pos(at))
        "!" -> { host.unsupported(at, "call of the Go ${stub.name}: a result type that has no conversion to Kotlin yet (the bind data is in the stub; S5-07 follow-up)"); null }
        else -> if (token.startsWith("fn:")) { host.unsupported(at, "the Go ${stub.name} is read as a value of a function type that Go and Kotlin spell differently (a Kotlin lambda can be assigned to it, a Go function value cannot be read yet)"); null } else host.goType(at, kotlinType)?.let { Conversion(it, value, host.pos(at)) }
    }

    /**
     * A call with two or three results of which some need a conversion (`bits.Mul32` returns two `uint32`): the values are converted one by one into the tuple, in a function
     * literal that is called at once (Go cannot convert the results of one call in an expression), the `error` of the Go function is thrown there (Q160).
     *
     * ```go
     * func() *rt.Pair[uint, uint] { _t1, _t2 := bits.Mul32(x, y); return &rt.Pair[uint, uint]{First: uint(_t1), Second: uint(_t2)} }()
     * ```
     */
    private fun convertedTuple(c: IrCall, stub: GoStub, goCall: Call): GoExpr? {
        val p = host.pos(c)
        val type = host.goType(c, c.type) as? GoType.Pointer ?: run { host.unsupported(c, "call of the Go ${stub.name}: its result is no tuple"); return null }
        val parts = (c.type as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.arguments?.map { (it as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type ?: return null } ?: return null
        val fields = listOf("First", "Second", "Third")
        val names = (1..stub.results).map { "_t$it" }
        val body = ArrayList<GoStmt>()
        body += Assign((names + if (stub.error) listOf("_err") else emptyList()).map { Ident(it, p) }, ":=", listOf(goCall), p)
        if (stub.error) body += check("_err", c)
        val elts = names.indices.map { i -> gokotlin.goast.KeyValue(Ident(fields[i], p), convertResult(Ident(names[i], p), stub.returns.getOrNull(i).orEmpty(), parts[i], c, stub) ?: return null, p) }
        body += gokotlin.goast.Return(listOf(Unary("&", CompositeLit(type.elem, elts, p), p)), p)
        return Call(gokotlin.goast.FuncLit(gokotlin.goast.Signature(emptyList(), listOf(gokotlin.goast.Param(null, type))), gokotlin.goast.Block(body, p), p), emptyList(), pos = p)
    }

    /** The call [goCall] with its results as Kotlin has them: the `error` thrown (or returned as a `Result`), several values a `Pair` / `Triple`, conversions. */
    private fun results(c: IrCall, callee: IrSimpleFunction, stub: GoStub, goCall: Call): GoExpr? {
        val p = host.pos(c)
        val n = stub.results
        val conv = stub.returns
        if (n >= 2 && conv.any { it.isNotEmpty() }) {
            if (stub.asResult) { host.unsupported(c, "fResult of the Go ${stub.name} with several results that need a conversion (call the throwing form and use runCatching)"); return null }
            return convertedTuple(c, stub, goCall)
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
