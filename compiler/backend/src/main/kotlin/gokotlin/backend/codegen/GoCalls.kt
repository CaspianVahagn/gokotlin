package gokotlin.backend.codegen

import gokotlin.backend.GoConstants
import gokotlin.backend.TypeMapper
import gokotlin.goast.Assign
import gokotlin.goast.BasicLit
import gokotlin.goast.LitKind
import gokotlin.goast.Call
import gokotlin.goast.CompositeLit
import gokotlin.goast.Conversion
import gokotlin.goast.GoExpr
import gokotlin.goast.GoStmt
import gokotlin.goast.GoType
import gokotlin.goast.Ident
import gokotlin.goast.Selector
import gokotlin.goast.Slice
import gokotlin.goast.Star
import gokotlin.goast.TypeExpr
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
import org.jetbrains.kotlin.ir.expressions.IrConstKind
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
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

    /**
     * The Go expression for the call [c] of the stub function or property getter [callee]; null after a diagnostic. [raw] (P-304): a func value that the call returns is Go's value
     * as it is, without the reader of [funcReader] (see [goFuncProducer]).
     */
    fun call(c: IrCall, callee: IrSimpleFunction, raw: Boolean = false): GoExpr? {
        val stub = GoStub.ofFunction(callee) ?: run { host.unsupported(c, "call of ${callee.name}: a declaration of a Go binding without its @GoName"); return null }
        // P-316: the `iterator()` of a defined Go map / slice type is no Go value, only a `for` loop walks it
        if (stub.recv == "range") { host.unsupported(c, "iterator() of the Go type ${(callee.parent as? IrClass)?.let { GoStub.of(it)?.name } ?: callee.parent}: only a `for` loop walks it (`for ((k, v) in x)` for a map, `for (e in x)` for a slice)"); return null }
        if (GoSlices.isMarker(stub)) return sliceMarker(c, stub)
        val targs = goTypeArguments(c, callee, stub) ?: return null
        val property = callee.correspondingPropertySymbol?.owner
        if (property != null) {
            if (property.setter === callee) { host.unsupported(c, "assignment to the Go ${describe(callee, stub)} used as a value"); return null }
            return read(c, callee, stub, raw)
        }
        if (GoSliceValues.isAdd(stub)) return appended(c, callee, stub)?.let { (place, element) -> rtCall("Append", addressOf(place, host.pos(c)), element, pos = host.pos(c)) }
        val p = host.pos(c)
        val receiver = receiver(c, callee) ?: if (hasReceiver(callee)) return null else null
        if (stub.recv == "elements") return elementsOf(c, stub, receiver ?: return null)
        if (stub.recv == "convert" || stub.recv == "operator") return integerMember(c, callee, stub, receiver ?: return null)
        if (stub.recv == "copy") {
            val x = receiver ?: return null
            // P-443: `s.items[0].copy()`: the element is read as a copy already
            return if ((c.arguments[0] as? IrCall)?.let { GoSlices.marker(it.symbol.owner) }?.recv == GoSlices.GET) x else rtCall("Ptr", Star(x, p), pos = p)
        }
        val fn: GoExpr = when {
            stub.recv == "call" -> receiver ?: return null
            receiver != null -> Selector(promoted(methodReceiver(receiver, callee, stub), stub, p), stub.name, p)
            else -> Selector(Ident(host.importPkg(stub.pkg, stub.pkgName.ifEmpty { null }), p), stub.name, p)
        }
        if (mixedUse(c, callee, stub)) return null
        val args = arguments(c, callee, stub) ?: return null
        val goCall = Call(fn, args.args, ellipsis = args.ellipsis, targs = targs, pos = p)
        return results(c, callee, stub, goCall, raw)
    }

    /**
     * P-799: the statement `b.add(x)` of a defined Go slice type: `b = append(b, x)`, or `rt.Append(&b, x)` when evaluating `x` may change `b` or `b` is behind a call
     * (Go leaves open whether it reads the operand `b` before or after a call in `x`). Null after a diagnostic.
     */
    fun append(c: IrCall, callee: IrSimpleFunction, stub: GoStub): GoStmt? {
        val (place, element) = appended(c, callee, stub) ?: return null
        val p = host.pos(c)
        if (GoSliceValues.addsInPlace(c) && GoSliceValues.isPlace(place)) return Assign(listOf(place), "=", listOf(Call(Ident("append", p), listOf(place, element), pos = p)), p)
        return gokotlin.goast.ExprStmt(rtCall("Append", addressOf(place, p), element, pos = p), p)
    }

    private fun addressOf(place: GoExpr, p: gokotlin.goast.SourcePos?): GoExpr = if (place is Star) place.x else Unary("&", place, p)

    /** The variable or field that the `add` [c] appends to, and the Go element. */
    private fun appended(c: IrCall, callee: IrSimpleFunction, stub: GoStub): Pair<GoExpr, GoExpr>? {
        val place = receiver(c, callee) ?: return null
        val type = GoStub.of(callee.parent as IrClass)?.name
        if (place !is Ident && place !is Selector && place !is Star) { host.unsupported(c, "`add` on a $type that is not read from a variable or a final property: the element would be lost, a $type is a Go slice; store it first: val x = ...; x.add(...)"); return null }
        return place to (arguments(c, callee, stub)?.args?.single() ?: return null)
    }

    /** P-799: `b.toList()` / `ip.toByteArray()` of a defined Go slice type: what Kotlin holds for the elements in a new slice. */
    private fun elementsOf(c: IrCall, stub: GoStub, receiver: GoExpr): GoExpr? {
        val token = stub.returns.firstOrNull().orEmpty()
        if (token.isNotEmpty() && token != "bytes") return convertResult(receiver, token, c.type, c, stub)
        val p = host.pos(c)
        return Call(Ident("append", p), listOf(CompositeLit(host.goType(c, c.type) ?: return null, pos = p), convertResult(receiver, token, c.type, c, stub) ?: return null), ellipsis = true, pos = p)
    }

    /**
     * P-799 (NG-021): a defined Go slice type made from what Kotlin holds for its elements. The value may change its slice (`sort.StringSlice.Sort`, `net.Buffers.WriteTo` consumes
     * it) and Kotlin's `List` does not change, so the slice is a new one: `append(sort.StringSlice{}, xs...)`, or the one that the conversion of the elements made
     * (`net.Buffers(rt.BytesList(xs))`), or the one that the argument itself is (`sort.StringSlice{"a", "b"}`). A `ByteArray` is the same memory, as wherever it goes to Go (P-166).
     */
    private fun ofElements(c: IrConstructorCall, stub: GoStub): GoExpr? {
        val p = host.pos(c)
        val named = host.goType(c, c.type) ?: return null
        val arg = c.arguments.firstOrNull() ?: run { host.unsupported(c, "constructor of ${(c.symbol.owner.parent as IrClass).name} without its elements"); return null }
        val cls = c.symbol.owner.parent as IrClass
        val given = (c.type as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.arguments.orEmpty()
        val subst = cls.typeParameters.withIndex().mapNotNull { (i, tp) -> (given.getOrNull(i) as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.let { tp.symbol to it.type } }.toMap()
        val declared = c.symbol.owner.parameters.single().type
        val type = if (subst.isEmpty()) declared else declared.substitute(subst)
        val value = host.exprAs(arg, type) ?: return null
        val token = stub.params.firstOrNull().orEmpty()
        return when {
            token.isNotEmpty() -> Conversion(named, convertArgument(value, token, c, stub, type) ?: return null, p)
            value is CompositeLit -> CompositeLit(named, value.elts, p)
            host.newSlice(value) -> Conversion(named, value, p)
            else -> Call(Ident("append", p), listOf(CompositeLit(named, pos = p), value), ellipsis = true, pos = p)
        }
    }

    /**
     * P-246: the call [call] of a Go function `(T, error)` / `error` as the site of an error check (see [TryShapes.errorCheck]): the Go call itself, whose
     * results the caller assigns (`x, err := f()`), the number of its value results (0 or 1), and [ErrorSite.value], which makes the Kotlin value of the Go
     * value (the conversion of the stub's result, `rt.Int8s(b)`). Null after a diagnostic.
     */
    class ErrorSite(val call: Call, val values: Int, val value: (GoExpr) -> GoExpr?, val plain: Call = call)

    fun errorSite(c: IrCall): ErrorSite? {
        val callee = c.symbol.owner
        val stub = GoStub.ofFunction(callee) ?: run { host.unsupported(c, "call of ${callee.name}: a declaration of a Go binding without its @GoName"); return null }
        val targs = goTypeArguments(c, callee, stub) ?: return null
        val p = host.pos(c)
        val receiver = receiver(c, callee) ?: if (hasReceiver(callee)) return null else null
        val fn: GoExpr = if (receiver != null) Selector(methodReceiver(receiver, callee, stub), stub.name, p)
            else Selector(Ident(host.importPkg(stub.pkg, stub.pkgName.ifEmpty { null }), p), stub.name, p)
        if (mixedUse(c, callee, stub)) return null
        val args = arguments(c, callee, stub) ?: return null
        val goCall = Call(fn, args.args, ellipsis = args.ellipsis, targs = targs, pos = p)
        // P-341: `n, err := rt.EOFLater(r.Read(buf))`, so the check sees the error that the throwing form throws; [ErrorSite.plain] is the call alone where both results are dropped
        return ErrorSite(eofLater(goCall, callee, stub), stub.results, { v -> convertResult(v, stub.returns.firstOrNull().orEmpty(), c.type, c, stub) }, goCall)
    }

    /**
     * P-240 (GK-091): the method `String() string` of the Go type [c] (a stub class: struct, named non-struct type or interface), declared by the stub or inherited from a
     * stub interface (a promoted method is declared, with its `via`); null when the Go type has none. Only the plain Go form counts: no parameter, one `string` result, no `error`.
     */
    private val STRINGER_RECEIVERS = setOf("value", "pointer", "interface")

    fun stringMethod(c: IrClass): IrSimpleFunction? {
        for (member in c.declarations) {
            val f = (member as? IrSimpleFunction)?.let { if (it.isFakeOverride) it.resolveFakeOverride() else it } ?: continue
            if (f.correspondingPropertySymbol != null || f.typeParameters.isNotEmpty()) continue
            if (f.parameters.any { it.kind != IrParameterKind.DispatchReceiver }) continue
            val stub = GoStub.of(f) ?: continue
            if (stub.name != "String" || stub.recv !in STRINGER_RECEIVERS || stub.error || stub.asResult || stub.results != 1 || stub.returns.any { it.isNotEmpty() }) continue
            if (f.returnType.isMarkedNullable() || f.returnType.classFqName?.asString() != "kotlin.String") continue
            return f
        }
        return null
    }

    /** P-240 (GK-091): `x.toString()` of a Go type with [stringMethod] [m] is `x.String()`, the receiver read as any call of [m] reads it ([call]). */
    fun stringCall(c: IrCall, m: IrSimpleFunction): GoExpr? {
        val receiver = c.arguments.getOrNull(0) ?: run { host.unsupported(c, "call of toString without a receiver"); return null }
        val call = org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl(c.startOffset, c.endOffset, m.returnType, m.symbol, 0, c.origin, null)
        call.arguments[0] = receiver
        return call(call, m)
    }

    /** P-433 (Q598, EV-012): the `String()` of the Go value [receiver] that a string template prints: the call [stringCall] makes for `x.toString()`. */
    fun stringOf(receiver: IrExpression, m: IrSimpleFunction): GoExpr? {
        val call = org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl(receiver.startOffset, receiver.endOffset, m.returnType, m.symbol, 0, null, null)
        call.arguments[0] = receiver
        return call(call, m)
    }

    /**
     * The explicit type arguments of the call of a generic Go function (`sync.OnceValue[int](f)`, P-19, Q159): the Go types of the Kotlin type arguments, in the order of the Go
     * type parameters, as the `typeParams` tokens of the stub say (P-26, ADR-0025 amendment). A class is a pointer in Kotlin and a struct by value in Go: written as the pointer `*Config` where
     * the Go signature uses the parameter bare (`slices.SortFunc[[]*Config, *Config]`), as the struct where it uses only `*T` (`atomic.Pointer[Config]`), reported where it uses both. A type parameter
     * with a core type (`S ~[]E`) has no Kotlin argument: it is the slice / map of the Go arguments of the others. The members of a generic Go type have none (the receiver's type decides).
     */
    private fun goTypeArguments(c: IrCall, callee: IrSimpleFunction, stub: GoStub): List<GoType>? {
        if (callee.typeParameters.isEmpty()) return emptyList()
        val tokens = stub.typeParams.ifEmpty { List(callee.typeParameters.size) { "" } }
        val named = HashMap<String, GoType>() // by the name of the Kotlin type parameter; lookups only
        var k = 0
        val firstPass = ArrayList<GoType?>()
        for (token in tokens) {
            if (token.startsWith("[]") || token.startsWith("map[")) { firstPass += null; continue }
            val tp = callee.typeParameters.getOrNull(k)
            val t = c.typeArguments.getOrNull(k)
            k++
            if (tp == null || t == null) { host.unsupported(c, "call of the generic Go declaration ${describe(callee, stub)} without the type argument ${tp?.name ?: token}"); return null }
            val go = host.goType(c, t) ?: return null
            if (token == "*" && TypeMapper.isInterface(t)) { host.unsupported(c, "the type argument ${TypeMapper.typeText(t)} of the generic Go declaration ${describe(callee, stub)}: the Go signature uses the type parameter ${tp.name} as `*${tp.name}`, a pointer to an interface value in Go, while Kotlin's `${TypeMapper.typeText(t)}?` is the interface value itself (use a class or a number)"); return null }
            val shaped = if (go is GoType.Pointer && TypeMapper.classOf(t) != null) {
                when (token) {
                    "*" -> go.elem
                    "!" -> { host.unsupported(c, "the type argument ${TypeMapper.typeText(t)} of the generic Go declaration ${describe(callee, stub)}: the Go signature uses the type parameter ${tp.name} both as `*${tp.name}` and as a bare ${tp.name}, which a class (a pointer in Kotlin, a struct by value in Go) cannot serve without a conversion (use a Go type that is not a struct: a number, String, Boolean, an interface)"); return null }
                    else -> go
                }
            } else go
            named[tp.name.asString()] = shaped
            firstPass += shaped
        }
        val out = ArrayList<GoType>()
        for ((i, token) in tokens.withIndex()) {
            val first = firstPass[i]
            if (first != null) { out += first; continue }
            if (token.startsWith("[]")) {
                out += GoType.Slice(named[token.removePrefix("[]")] ?: run { host.unsupported(c, "the type argument ${token.removePrefix("[]")} of the generic Go declaration ${describe(callee, stub)} is not known"); return null })
            } else {
                val key = token.substringAfter("map[").substringBefore("]")
                val value = token.substringAfter("]")
                out += GoType.Map(named[key] ?: run { host.unsupported(c, "the type argument $key of the generic Go declaration ${describe(callee, stub)} is not known"); return null }, named[value] ?: run { host.unsupported(c, "the type argument $value of the generic Go declaration ${describe(callee, stub)} is not known"); return null })
            }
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
        // P-443: the slice of another field with the same Go elements is stored as it is (`t.Items = s.Items`)
        (value as? IrCall)?.takeIf { GoSlices.marker(it.symbol.owner)?.recv == GoSlices.SLICE }?.let { v ->
            return Assign(listOf(target), "=", listOf(sliceOf(v.arguments[0] ?: return null) ?: return null), p)
        }
        // P-287: a lambda written at the place is the Go func literal of the field's type itself (`cmd.Cancel = func() error { ... }`)
        val token = stub.returns.firstOrNull().orEmpty()
        directLambda(value, token)?.let { return Assign(listOf(target), "=", listOf(goLambda(it, token) ?: return null), p) }
        // P-304: a func value that Go made (`c2.checkRedirect = c1.checkRedirect`) is stored as it is
        goMade(value, token, type)?.let { return Assign(listOf(target), "=", listOf(it() ?: return null), p) }
        val given = host.exprAs(value, type) ?: return null
        // P-65: a `MutableList` is the pointer `*[]T`, the field is the slice itself: the slice is stored (`cmd.Env = *l`). Go and Kotlin hold the same elements from then on, but not the same
        // length: an `add` to the list that happens later is not seen by the field (docs/dialect.md, Calling Go)
        val slice = if (TypeMapper.isMutableList(type)) (IntrinsicCodegen.boxedSlice(given, host.importPkg(Templates.RT)) ?: Star(given, p)) else given
        val v = if (token.startsWith(PTR)) numberPointer(slice, token.removePrefix(PTR), p) else convertArgument(slice, token, c, stub, type) ?: return null
        return Assign(listOf(target), "=", listOf(v), p)
    }

    /**
     * P-442 (MQ-014): the box [given] of a Kotlin number (`UInt?`, Go's `*uint`) as the pointer to a new variable of the Go type [elem] (`uint32`) that a Go field takes: `nil` for
     * null, `rt.Ptr(uint32(60))` for a value that was just boxed, else `rt.ConvertPtr[uint32](x)`.
     */
    private fun numberPointer(given: GoExpr, elem: String, p: gokotlin.goast.SourcePos?): GoExpr {
        val type = GoType.Named(null, elem)
        if (given is Ident && given.name == "nil") return given
        val boxed = (given as? Call)?.takeIf { it.isRt("Ptr") }?.args?.singleOrNull()
        if (boxed != null) return rtCall("Ptr", Conversion(type, (boxed as? Conversion)?.x?.takeIf { it is BasicLit } ?: boxed, p), pos = p)
        // the value of another such field (`q.expiry = p.expiry`): one copy, `rt.ConvertPtr[uint32](p.Expiry)`
        val source = (given as? Call)?.takeIf { it.isRt("ConvertPtr") }?.args?.singleOrNull() ?: given
        return Call(Selector(rt(), "ConvertPtr", p), listOf(source), targs = listOf(type), pos = p)
    }

    /** [this] is `rt.<name>(...)`. */
    private fun Call.isRt(name: String): Boolean = (fn as? Selector)?.let { it.sel == name && (it.x as? Ident)?.name == rt().name } == true

    /**
     * P-64: the members that the stub of a named Go integer type adds. `x.toInt()` / `x.toLong()` is the Go conversion `int(x)` / `int64(x)`; `a + b`, `a - b` are Go's own, and so are
     * `a * n`, `a / n` where a number that is no literal is converted to the type first (`time.Second * time.Duration(n)`, Go does not multiply a `Duration` by an `int`).
     */
    private fun integerMember(c: IrCall, callee: IrSimpleFunction, stub: GoStub, receiver: GoExpr): GoExpr? {
        val p = host.pos(c)
        val underlying = (callee.parent as? IrClass)?.let { GoStub.of(it) }?.underlying.orEmpty()
        if (stub.recv == "convert") return Conversion(host.goType(c, c.type) ?: return null, receiver, p)
        // P-74: `inv()` is `^x`; `a.compareTo(b)` called by name has no Go operator (`a > b` is handled where the comparison is)
        if (stub.name == "compareTo") { host.unsupported(c, "explicit compareTo of a named Go integer type (use the operators < <= > >=)"); return null }
        val argIndex = callee.parameters.indexOfFirst { it.kind == IrParameterKind.Regular }
        if (argIndex < 0) {
            // P-479: `-d` of a constant `d` whose negation the type does not hold
            val negated = goConstant(c.dispatchReceiver)?.value?.negate()
            val x = if (stub.name == "-" && negated != null && !fitsIn(underlying, negated)) variable(receiver, p) else receiver
            return gokotlin.goast.Unary(stub.name, x, p)
        }
        val arg = c.arguments[argIndex] ?: run { host.unsupported(c, "call of ${callee.name} without an argument"); return null }
        val own = callee.parameters[argIndex].type.let { TypeMapper.classOf(it) != null }
        val constant = goConstant(arg)
        // P-479: a constant zero divisor is a Go compile error; Kotlin throws at run time
        if ((stub.name == "/" || stub.name == "%") && constant?.value?.signum() == 0) {
            val zero = Call(Selector(rt(), "ZeroDivisor"), emptyList(), pos = p)
            val type = (callee.parent as? IrClass)?.let { GoStub.of(it) }?.let { GoType.Named(host.importPkg(it.pkg, it.pkgName.ifEmpty { null }), it.name) } ?: return null
            return gokotlin.goast.Binary(stub.name, receiver, Conversion(type, zero, p), p)
        }
        val operand = host.expr(arg) ?: return null
        val wrapped = constant != null && overflows(stub.name, goConstant(c.dispatchReceiver), constant, underlying)
        val rhs = if (wrapped) variable(operand, p) else operand
        // a value of `rt.Variable` has a Go type: it is converted where the constant would have taken the type of the context
        val converted = if (own || arg is IrConst && !wrapped || stub.name == "<<" || stub.name == ">>") rhs else (callee.parent as? IrClass)?.let { GoStub.of(it) }?.let { Conversion(GoType.Named(host.importPkg(it.pkg, it.pkgName.ifEmpty { null }), it.name), rhs, p) } ?: rhs
        return gokotlin.goast.Binary(stub.name, receiver, converted, p)
    }

    /** P-479: an expression that is a constant in the Go written for it; [value] is null where only Go knows it (a package constant such as `time.Second`). */
    private class GoValue(val value: java.math.BigInteger?)

    private fun goConstant(e: IrExpression?): GoValue? {
        GoConstants.of(e)?.let { return it.int?.let(::GoValue) }
        if (e is IrConstructorCall) {
            val stub = GoStub.of(e.symbol.owner) ?: return null
            return if (stub.recv == "convert") goConstant(e.arguments.firstOrNull()) else null
        }
        if (e !is IrCall) return null
        val stub = GoStub.ofFunction(e.symbol.owner) ?: return null
        // a package variable reads the same way: taken as a constant, which costs at most one call
        if (stub.recv.isEmpty() && e.symbol.owner.correspondingPropertySymbol != null && e.arguments.isEmpty()) return GoValue(null)
        if (stub.recv != "operator" || e.arguments.size != 2) return null
        val l = goConstant(e.arguments[0]) ?: return null
        val r = goConstant(e.arguments[1]) ?: return null
        return GoValue(if (l.value != null && r.value != null) apply(stub.name, l.value, r.value) else null)
    }

    private fun apply(op: String, l: java.math.BigInteger, r: java.math.BigInteger): java.math.BigInteger? = when (op) {
        "+" -> l + r
        "-" -> l - r
        "*" -> l * r
        "/" -> if (r.signum() == 0) null else l.divide(r)
        "%" -> if (r.signum() == 0) null else l.rem(r)
        "<<" -> if (r.signum() < 0 || r > java.math.BigInteger.valueOf(64)) null else l.shiftLeft(r.toInt())
        else -> null
    }

    private fun fitsIn(underlying: String, v: java.math.BigInteger): Boolean {
        val unsigned = underlying.startsWith("uint") || underlying == "byte"
        val bits = underlying.removePrefix("u").removePrefix("int").toIntOrNull() ?: if (underlying == "byte") 8 else if (underlying == "rune") 32 else if (underlying == "int" || underlying == "uint" || underlying == "uintptr") 64 else return true
        return if (unsigned) v.signum() >= 0 && v.bitLength() <= bits else v.bitLength() < bits
    }

    /**
     * P-479: true when Go could reject `receiver <op> operand` of a defined number type as a constant expression: the operand or the result does not
     * fit, a negative shift count, or, beside a package constant whose value is not known here, an operand large enough to overflow 64 bits.
     */
    private fun overflows(op: String, receiver: GoValue?, operand: GoValue, underlying: String): Boolean {
        val v = operand.value ?: return false
        val shift = op == "<<" || op == ">>"
        if (shift && v.signum() < 0) return true
        if (!shift && !fitsIn(underlying, v)) return true
        if (receiver == null) return false
        val known = receiver.value ?: return if (op == "<<") v > java.math.BigInteger.valueOf(20) else v.abs().bitLength() > 20
        val result = apply(op, known, v) ?: return op == "<<"
        return !fitsIn(underlying.ifEmpty { "int64" }, result)
    }

    /** P-479: [x] as a value that Go does not see as a constant. */
    private fun variable(x: GoExpr, p: gokotlin.goast.SourcePos?): GoExpr = Call(Selector(rt(), "Variable"), listOf(x), pos = p)

    /**
     * P-181 (ADR-0049): the integer literal of `FileMode(384)` / `FileMode(0b110_000_000)` written as Go writes a file mode, `0o600`. Only `io/fs.FileMode` (`os.FileMode` is an
     * alias of it) and only a permission value from 1 to `0o777`; null for anything else (the type bits such as `ModeDir`, 0, a value that is not a literal).
     */
    private fun fileModeLiteral(named: GoStub, arg: IrExpression): GoExpr? {
        if (named.pkg != "io/fs" || named.name != "FileMode") return null
        val c = arg as? IrConst ?: return null
        val v = (c.value as? Number)?.takeIf { c.kind == IrConstKind.Int || c.kind == IrConstKind.Long }?.toLong() ?: return null
        if (v < 1 || v > 0b111_111_111) return null
        return BasicLit(LitKind.INT, "0o" + v.toString(8), host.pos(arg))
    }

    /** `&pkg.T{}`: the zero value of a Go struct (`T()` in Kotlin); `make(pkg.M)` / `pkg.S{}` for a defined map / slice type (P-158), [ofElements] for a slice type with elements (P-799). */
    fun constructor(c: IrConstructorCall): GoExpr? {
        val cls = c.symbol.owner.parent as IrClass
        val stub = GoStub.of(c.symbol.owner)
        // P-64: `FileMode(0b110100100)` is the Go conversion `os.FileMode(420)`
        if (stub != null && stub.recv == "convert") {
            val named = GoStub.of(cls) ?: run { host.unsupported(c, "constructor of ${cls.name}: a class without its @GoName"); return null }
            val arg = c.arguments.firstOrNull() ?: run { host.unsupported(c, "constructor of ${cls.name} without a value"); return null }
            val value = fileModeLiteral(named, arg) ?: host.expr(arg) ?: return null
            // P-479: `FileMode(MAX)` of a `uint32`: Go converts a value, it rejects the constant
            val constant = goConstant(arg)?.value
            val fitting = if (constant != null && !fitsIn(GoStub.of(cls)?.underlying.orEmpty(), constant)) variable(value, host.pos(c)) else value
            return Conversion(GoType.Named(host.importPkg(named.pkg, named.pkgName.ifEmpty { null }), named.name), fitting, host.pos(c))
        }
        if (stub == null || (stub.recv != "zero" && stub.recv != "make" && stub.recv != "empty" && stub.recv != "elements")) { host.unsupported(c, "constructor of ${cls.name} (a Go type without a zero-value constructor)"); return null }
        val tokens = GoStub.of(cls)?.typeParams.orEmpty()
        for ((i, t) in (c.type as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.arguments.orEmpty().withIndex()) {
            val arg = (t as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type ?: run { host.unsupported(c, "the zero value of the generic Go type ${cls.name} with a star projection"); return null }
            if (tokens.getOrNull(i) == "*" && TypeMapper.isInterface(arg)) {
                host.unsupported(c, "the type argument ${TypeMapper.typeText(arg)} of the generic Go type ${cls.name}: the Go type uses the type parameter ${cls.typeParameters.getOrNull(i)?.name} as a pointer, a pointer to an interface value in Go, while Kotlin's `${TypeMapper.typeText(arg)}?` is the interface value itself (use a class or a number)"); return null
            }
            if (tokens.getOrNull(i) == "!" && TypeMapper.classOf(arg) != null) {
                host.unsupported(c, "the type argument ${TypeMapper.typeText(arg)} of the generic Go type ${cls.name}: the Go type uses the type parameter ${cls.typeParameters.getOrNull(i)?.name} both as a pointer and as a bare value, which a class (a pointer in Kotlin, a struct by value in Go) cannot serve without a conversion (use a Go type that is not a struct: a number, String, Boolean, an interface)"); return null
            }
        }
        if (stub.recv == "elements") return ofElements(c, stub)
        // P-158 (GK-019): a defined map type is `make(T)` (its zero value, a nil map, panics on a write), a defined slice type the empty `T{}`; Kotlin holds both as the Go value
        if (stub.recv == "make" || stub.recv == "empty") {
            val type = host.goType(c, c.type) ?: return null
            return if (stub.recv == "make") Call(Ident("make", host.pos(c)), listOf(TypeExpr(type)), pos = host.pos(c)) else CompositeLit(type, pos = host.pos(c))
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
            else -> Selector(Ident(host.importPkg(stub.pkg, stub.pkgName.ifEmpty { null }), p), stub.name, p)
        }
        val args = arguments(c, callee, stub) ?: return null
        return MultiValue(Call(fn, args.args, ellipsis = args.ellipsis, pos = p), stub.results, stub.error, stub.nonNull, goSymbol(callee, stub))
    }

    /**
     * A Go call that returns [values] values and, when [error], an `error` after them. [nonNull]: the values (0-based) that the stub declares non-null although Go may return `nil` (P-160), checked
     * after the assignment by [checkNonNull]; [what] names the Go declaration in the message.
     */
    class MultiValue(val call: Call, val values: Int, val error: Boolean, val nonNull: List<Int> = emptyList(), val what: String = "")

    /** P-160: `rt.NonNilResults("context.WithCancel", ctx, cancel)`, the check of the variables [names] that a destructuring of a [MultiValue] assigned; null when none is to be checked. */
    fun checkNonNull(multi: MultiValue, names: List<String>, at: IrElement): GoStmt? {
        val checked = multi.nonNull.mapNotNull { names.getOrNull(it)?.takeIf { n -> n != "_" } }
        if (checked.isEmpty()) return null
        val p = host.pos(at)
        return gokotlin.goast.ExprStmt(rtCall("NonNilResults", gokotlin.goast.BasicLit.string(multi.what, p), *checked.map { Ident(it, p) }.toTypedArray(), pos = p), p)
    }

    /**
     * P-160 (ADR-0048): the Go value [x] of the value result [index] of a call (or the read of a package variable), `rt.NonNil(x, "context.Background")` when the stub declares it non-null although
     * Go may return `nil` there (`@GoName(nonNull = ...)`): a `nil` is a `NullPointerException` at the call, naming the Go declaration, not a nil dereference somewhere later. [x] itself otherwise.
     */
    private fun nonNull(x: GoExpr, index: Int, callee: IrSimpleFunction, stub: GoStub, p: gokotlin.goast.SourcePos?): GoExpr =
        if (index in stub.nonNull) rtCall("NonNil", x, gokotlin.goast.BasicLit.string(goSymbol(callee, stub), p), pos = p) else x

    /** The Go declaration of a stub as Go code writes it: `context.Background`, `http.Request.Context`, `tea.Cmd` (the call of a func value), with the package clause name. */
    private fun goSymbol(callee: IrSimpleFunction, stub: GoStub): String {
        val cls = (callee.parent as? IrClass)?.let { GoStub.of(it) }
        val owner = cls ?: stub
        val qualifier = owner.pkgName.ifEmpty { gokotlin.goast.ImportRegistry.defaultName(owner.pkg) }
        return listOfNotNull(qualifier, cls?.name, stub.name.ifEmpty { null }).joinToString(".")
    }

    /** `rt.Check(err)`: the statement that throws the `error` held by the variable [name]. */
    fun check(name: String, at: IrElement): GoStmt = gokotlin.goast.ExprStmt(rtCall("Check", Ident(name), pos = host.pos(at)), host.pos(at))

    // ------------------------------------------------------------ pieces

    private fun describe(f: IrSimpleFunction, stub: GoStub): String {
        val cls = (f.parent as? IrClass)?.let { GoStub.of(it)?.name }
        val pkg = GoStub.packageOf(f).orEmpty()
        return (if (cls != null) "$pkg.$cls." else if (pkg.isNotEmpty()) "$pkg." else "") + stub.name
    }

    /**
     * True when the stub [callee] is called on a Go receiver: a member, or the `Result` twin of a method of a Go interface, which the stub writes as an extension function of
     * the interface (`external fun Conn.closeResult()`, P-441; a member would be one more method that every Kotlin implementation has to have).
     */
    private fun hasReceiver(callee: IrSimpleFunction): Boolean = callee.parameters.any { it.kind == IrParameterKind.DispatchReceiver || it.kind == IrParameterKind.ExtensionReceiver }

    /** The Go receiver of a member or of a twin of an interface method, or null for a function (and after a diagnostic: check [hasReceiver]). */
    private fun receiver(c: IrCall, callee: IrSimpleFunction): GoExpr? {
        val index = callee.parameters.indexOfFirst { it.kind == IrParameterKind.DispatchReceiver || it.kind == IrParameterKind.ExtensionReceiver }
        if (index < 0) return null
        val r = c.arguments[index] ?: run { host.unsupported(c, "call of ${callee.name} without a receiver"); return null }
        // P-441: the receiver of a twin of an interface method that is a `T : Closer` has no Go method set: the interface value (`rt.Widen[io.Closer](x)`), as for any argument
        val param = callee.parameters[index]
        if (param.kind == IrParameterKind.ExtensionReceiver && (r.type as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.classifier is org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol) return host.exprAs(r, param.type)
        return receiverOf(r)
    }

    /**
     * The Go expression of a receiver. A struct field that is a struct (`r.min.x`) is read as the address of the field, which is what Kotlin's reference is; as the receiver of
     * a selector or a method call Go takes the address itself, so the field is written as it is (`r.Min.X`, not `(&r.Min).X`).
     */
    private fun receiverOf(r: IrExpression): GoExpr? {
        val getter = (r as? IrCall)?.symbol?.owner
        val stub = getter?.let { GoStub.ofFunction(it) }
        // P-443: an element of a Go slice of structs is addressable: `s.Items[i].Name`
        if (stub?.recv == GoSlices.PLACE) return host.expr(r.arguments[0] ?: return null)
        if (getter != null && stub != null && getter.correspondingPropertySymbol?.owner?.getter === getter && stub.returns.firstOrNull() == "val" && !isGeneric(getter)) return place(r, getter, stub)
        return host.expr(r)
    }

    /**
     * P-112 (Q451): a method with a value receiver called on `rt.Ptr(f())`, the box that Kotlin's pointer to a struct that a call returned is, is called on `f()` itself: Go copies the receiver
     * either way, so the chain `style.Foreground(c).Bold(true)` keeps the value and only its end is boxed (`rt.Ptr(lipgloss.NewStyle().Foreground(c).Bold(true))`).
     */
    private fun unboxed(x: GoExpr): GoExpr {
        val call = x as? Call ?: return x
        val fn = call.fn as? Selector ?: return x
        return if (fn.sel == "Ptr" && call.args.size == 1 && (fn.x as? Ident)?.name == rt().name) call.args.single() else x
    }

    /** What the method of [stub] is called on. P-816: a pointer-receiver method of the value in a box takes the box, `n.Add(..)`, which is Go's short form of `(*n).Add(..)`. */
    private fun methodReceiver(x: GoExpr, callee: IrSimpleFunction, stub: GoStub): GoExpr = when {
        stub.recv == "value" -> unboxed(x)
        stub.recv == "pointer" && x is Star && (callee.parent as? IrClass)?.let { GoStub.isValue(it) } == true -> x.x
        else -> x
    }

    /** The receiver [x] with the embedded fields that a promoted member comes through (`x.Reader.Read`). */
    private fun promoted(x: GoExpr, stub: GoStub, p: gokotlin.goast.SourcePos?): GoExpr =
        if (stub.via.isEmpty()) x else stub.via.split('.').fold(x) { acc, field -> Selector(acc, field, p) }

    /** The place of a field or variable: `x.Name` or `pkg.Name`. */
    private fun place(c: IrCall, callee: IrSimpleFunction, stub: GoStub): GoExpr? {
        val p = host.pos(c)
        val receiver = receiver(c, callee)
        if (callee.dispatchReceiverParameter != null) return Selector(promoted(receiver ?: return null, stub, p), stub.name, p)
        return Selector(Ident(host.importPkg(stub.pkg, stub.pkgName.ifEmpty { null }), p), stub.name, p)
    }

    /** P-76, P-442: the Go place of a read of a function (`client.CheckRedirect`) or `*uint32` field / variable without its conversion, for `== nil`; null for anything else. */
    fun funcPlace(c: IrCall): GoExpr? {
        val callee = c.symbol.owner
        val stub = GoStub.ofFunction(callee) ?: return null
        if (callee.correspondingPropertySymbol?.owner?.getter !== callee || stub.returns.firstOrNull()?.let { it.startsWith("fn:") || it.startsWith(PTR) } != true) return null
        return place(c, callee, stub)
    }

    /** `x.Name` / `pkg.Name`; a `MutableList` or a struct held by value is the address of the place, so that a change through it is a change of the Go value. */
    private fun read(c: IrCall, callee: IrSimpleFunction, stub: GoStub, raw: Boolean = false): GoExpr? {
        val p = host.pos(c)
        val place = place(c, callee, stub) ?: return null
        val token = stub.returns.firstOrNull().orEmpty()
        if (TypeMapper.isMutableList(callee.returnType)) return Unary("&", place, p)
        if (GoSlices.isMapPlace(c)) return place // P-452: the Go map itself, each use converts what it moves (GoSliceFieldLowering)
        return when {
            token == "val" -> Unary("&", place, p)
            raw && token.startsWith("fn:") -> nonNull(place, 0, callee, stub, p)
            else -> convertResult(nonNull(place, 0, callee, stub, p), token, c.type, c, stub)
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

    /** What a non-null Kotlin value that goes to a Go pointer parameter (`*string`, bound as `String?`) is (P-107). */
    private sealed interface PointerArg {
        /** A `var` (local, property, field): the Go argument is its address `&place`, so that the Go function writes into it. */
        class Address(val place: GoExpr) : PointerArg
        /** A `val` of the program: no address, a write through the pointer would be lost. */
        class Immutable(val what: String) : PointerArg
        /** A constant, a call, any other expression: a pointer to a copy (`rt.Ptr(v)`). */
        data object Copy : PointerArg
    }

    /**
     * P-107: the argument [a] of a pointer parameter (`String?` for `*string`). A non-null `var` is passed by address (`flag.StringVar(&name, ...)`, the variable
     * lives on the heap as Go's escape analysis decides), a non-null `val` is reported (the write would go into a copy and be lost, silently), everything else is boxed as before.
     * A nullable argument is the box itself and not looked at.
     */
    private fun pointerArgument(a: IrExpression): PointerArg {
        if (a.type.isMarkedNullable() || TypeMapper.isBoxed(a.type)) return PointerArg.Copy
        if (a is IrGetValue) {
            val v = a.symbol.owner
            if ((v as? org.jetbrains.kotlin.ir.declarations.IrVariable)?.isVar == true) return host.expr(a)?.let { PointerArg.Address(it) } ?: PointerArg.Copy
            return PointerArg.Immutable("the value `${v.name}` (a val or a parameter)")
        }
        val getter = (a as? IrCall)?.symbol?.owner ?: return PointerArg.Copy
        val property = getter.correspondingPropertySymbol?.owner ?: return PointerArg.Copy
        if (property.getter !== getter) return PointerArg.Copy
        val goStub = GoStub.ofFunction(getter)
        if (goStub != null) {
            // a field of a Go struct that Kotlin writes: its address
            if (!property.isVar || goStub.returns.firstOrNull().orEmpty().isNotEmpty()) return PointerArg.Copy
            return place(a, getter, goStub)?.let { PointerArg.Address(it) } ?: PointerArg.Copy
        }
        if (property.backingField == null || getter.origin != org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR) return PointerArg.Copy
        if (!property.isVar) return PointerArg.Immutable("the `val` property `${property.name}`")
        val g = host.expr(a)
        return if (g is Selector || g is Ident) PointerArg.Address(g) else PointerArg.Copy
    }

    /** P-443: the conversion of a marker call of [GoSlices], put around an element or a whole list of a Go slice whose elements Kotlin holds in another form. */
    private fun sliceMarker(c: IrCall, stub: GoStub): GoExpr? {
        val a = c.arguments[0] ?: return null
        val p = host.pos(c)
        val token = stub.returns[0]
        val element = GoSlices.elementToken(token)
        return when (stub.recv) {
            GoSlices.ELEMENT -> {
                val type = c.type
                directLambda(a, element)?.let { return goLambda(it, element) }
                goMade(a, element, type)?.let { return it() }
                convertArgument(host.exprAs(a, type) ?: return null, element, c, stub, type)
            }
            GoSlices.ITEMS -> convertArgument((if (gokotlin.backend.Builtins.isArrayClass(a.type.classFqName?.asString())) host.expr(a) else host.exprAs(a, c.type)) ?: return null, token, c, stub, c.type)
            GoSlices.GET -> sliceElement(c, host.expr(a) ?: return null, stub)
            GoSlices.MAP_GET -> {
                val key = c.arguments[1] ?: return null
                rtCall("Lookup", host.expr(a) ?: return null, host.exprAs(key, key.type) ?: return null, pos = p)
            }
            GoSlices.PLACE -> Unary("&", host.expr(a) ?: return null, p)
            GoSlices.SLICE -> Unary("&", sliceOf(a) ?: return null, p)
            else -> convertResult(sliceOf(a) ?: return null, token, c.type, c, stub)
        }
    }

    /** P-443: the Go slice behind the read [a] of a field or of a local that holds its address, `s.Items` / `*xs`; a Go map is no address (P-452). */
    private fun sliceOf(a: IrExpression): GoExpr? = host.expr(a)?.let { if (!TypeMapper.isMutableList(a.type)) it else if (it is Unary && it.op == "&") it.x else Star(it, host.pos(a)) }

    /** P-443: the element [x] that Go holds as the Kotlin element of the marker call [c]. */
    private fun sliceElement(c: IrCall, x: GoExpr, stub: GoStub): GoExpr? = convertResult(x, GoSlices.elementToken(stub.returns[0]), c.type, c, stub)

    /** P-443: a `for` over the converted list [list] ([GoSlices.LIST]): the Go slice, and the conversion of the element that a turn has; null for any other expression. */
    fun sliceRange(list: IrExpression, elementType: IrType): Pair<GoExpr, (GoExpr) -> GoExpr?>? {
        val c = list as? IrCall ?: return null
        val stub = GoSlices.marker(c.symbol.owner)?.takeIf { it.recv == GoSlices.LIST } ?: return null
        val token = GoSlices.elementToken(stub.returns[0])
        val slice = sliceOf(c.arguments[0] ?: return null) ?: return null
        // the loop variable is a new struct per turn, its address is the copy
        return slice to { x -> if (token == "val") Unary("&", x, x.pos) else convertResult(x, token, elementType, c, stub) }
    }

    /**
     * P-108: a member of a generic Go struct whose type parameter `T` the Go type uses both as `*T` and bare (`Select[T].Value(*T)` with `Options(...Option[T])`): with a class as the type
     * argument Go's `T` is the pointer `*Jdk` (what Kotlin holds) and `*T` is `**Jdk`, which Kotlin has no value for. Reported where such a member is called (true after the diagnostic).
     */
    private fun mixedUse(c: IrCall, callee: IrSimpleFunction, stub: GoStub): Boolean {
        val owner = callee.parent as? IrClass ?: return false
        val tokens = GoStub.of(owner)?.typeParams ?: return false
        if (tokens.none { it == "!" }) return false
        val subst = substitution(c, callee)
        val declared = callee.parameters.filter { it.kind == IrParameterKind.Regular }.map { it.type } + callee.returnType
        for (t in declared) {
            if (!t.isMarkedNullable()) continue
            val tp = (t as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.classifier as? org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol ?: continue
            val index = owner.typeParameters.indexOfFirst { it.symbol == tp }
            if (index < 0 || tokens.getOrNull(index) != "!") continue
            val arg = subst[tp] ?: continue
            if (TypeMapper.classOf(arg) != null) {
                host.unsupported(c, "call of the Go ${describe(callee, stub)} with the class ${TypeMapper.typeText(arg)} as type argument: the Go type uses its type parameter ${owner.typeParameters[index].name} both as `*${owner.typeParameters[index].name}` and bare, and for a class (a pointer in Kotlin) that would be a `**` which Kotlin has no value for (bind the value with an `Accessor`, or use a String, a number, an interface)")
                return true
            }
        }
        return false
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
                if (TypeMapper.isHashed(type)) { host.unsupported(a, "a Set or Map whose keys are compared by hashCode / equals is an rt.HashSet / rt.HashMap, not a Go map, so it cannot be passed to the parameter '${param.name}' of the Go ${describe(callee, stub)}; pass a List of its keys or entries"); return null }
                if (token.isEmpty() && TypeMapper.isBoxed(type)) {
                    when (val kind = pointerArgument(a)) {
                        is PointerArg.Address -> { args += Unary("&", kind.place, host.pos(a)); continue }
                        is PointerArg.Immutable -> { host.unsupported(a, "${kind.what} is passed to the pointer parameter '${param.name}' of the Go ${describe(callee, stub)}, which may write through it: a `val` has no address (declare it `var`, or pass a copy as a value of the nullable type `${TypeMapper.typeText(type)}`)"); return null }
                        PointerArg.Copy -> {}
                    }
                }
                goMade(a, token, type)?.let { args += it() ?: return null; continue }
                val direct = directLambda(a, token)
                if (direct != null) { args += goLambda(direct, token) ?: return null; continue }
                errorIntoAny(a, param.type, token)?.let { args += it() ?: return null; continue }
                errorValue(a, type, token)?.let { args += it() ?: return null; continue }
                args += aliasConverted(convertArgument(host.exprAs(a, type) ?: return null, token, c, stub, type) ?: return null, a, type, token, c)
                continue
            }
            if (a == null) continue // no element: an empty Go variadic
            if (a !is IrVararg) { host.unsupported(c, "vararg argument of ${callee.name}"); return null }
            val parts = a.elements.map { if (it is IrSpreadElement) it.expression to true else (it as IrExpression) to false }
            if (parts.any { it.second }) {
                // P-115: a spread of Go structs by value (token `val`) is converted as a slice, `rt.DerefAll(list)...`
                // P-304: the elements of a Kotlin array of function values are Kotlin's (a value that Go made was read through the reader of P-76): each needs the wrapper of P-65
                if (parts.size == 1 && token.startsWith("fn:")) { host.unsupported(c, "a spread of function values into the Go variadic '${param.name}' of ${callee.name}: Go's func type has an `error` where Kotlin's has a GoError, so each value needs a conversion that a spread cannot make (pass the values one by one, `${callee.name}(a, b)`)"); return null }
                if (parts.size != 1 || (token.isNotEmpty() && token != "val")) { host.unsupported(c, "a spread argument mixed with others, or of a type that needs a conversion, in the call of the Go function ${callee.name}"); return null }
                // P-120 (Q475): a variadic of a defined Go func type (`...tea.Cmd`) takes `[]tea.Cmd`; the Kotlin array is `[]func() uv.Event`, which Go does not convert, so `rt.ConvertAll[tea.Cmd](xs)...`
                val named = param.varargElementType?.let { GoImplements.namedType(it) }
                val elem = param.varargElementType!!.let { if (subst.isEmpty()) it else it.substitute(subst) }
                args += if (token == "val") rtCall("DerefAll", host.expr(parts[0].first) ?: return null, pos = host.pos(parts[0].first))
                    else if (named != null) Call(Selector(Ident(host.importPkg(Templates.RT), host.pos(parts[0].first)), "ConvertAll", host.pos(parts[0].first)), listOf(host.expr(parts[0].first) ?: return null), targs = listOf(GoType.Named(host.importPkg(named.pkg, named.pkgName.ifEmpty { null }), named.name)), pos = host.pos(parts[0].first))
                    // P-224 (Q570): an array of another Go element type (`[]*int` into `...any`) is copied into a slice of the variadic's (`rt.WidenList[any](xs)...`)
                    else host.spreadAs(parts[0].first, elem) ?: return null
                ellipsis = true
            } else {
                // P-221 (Q568): each element is converted to the element type as a single argument is: a box (`Int?`) given to a `...any` is its value or nil
                // (`rt.AnyOrNil`), a nil class pointer a nil interface (`rt.IfaceOrNil`); P-219: a value of a type parameter is Kotlin's `Any?` of it (`rt.Erase`)
                val elem = param.varargElementType!!.let { if (subst.isEmpty()) it else it.substitute(subst) }
                for ((e, _) in parts) {
                    // P-304: an element that Go made goes back as it is; a lambda written at the place is Go's func literal (P-287), another function value gets the wrapper (P-65)
                    goMade(e, token, elem)?.let { args += it() ?: return null; continue }
                    val direct = directLambda(e, token)
                    if (direct != null) { args += goLambda(direct, token) ?: return null; continue }
                    errorIntoAny(e, param.varargElementType!!, token)?.let { args += it() ?: return null; continue }
                    errorValue(e, elem, token)?.let { args += it() ?: return null; continue }
                    args += convertArgument(host.exprAs(e, elem) ?: return null, token, c, stub, elem) ?: return null
                }
            }
        }
        return GoArgs(args, ellipsis)
    }

    /**
     * P-404 (Q797): the Go value of the argument [a] for a Go parameter of type `any` ([declared], the parameter's or the vararg element's type before the substitution of the
     * call's type arguments, is Kotlin's `Any` / `Any?`; a type parameter is not: Go's `T` is the type the caller names, `rt.GoError` for a `T = GoError`). A Go error is
     * Go's `error` there, as for a parameter of type `error` (`rt.ErrorOf`), so fmt prints Go's text (`EOF`, not `GoError: EOF`), `%w` wraps the Go error itself and `%T`
     * is its Go type:
     * - a value of the static type `GoError` / `GoError?` (a smart cast included) is `rt.ErrorOf(x)`, a Go error value read from Go (`rt.WrapError(io.EOF)`) the value itself;
     * - a value of the static type `Throwable` / `Exception` (nullable or not, the classes of which GoError is a subclass) may hold a GoError: `rt.ErrorOfThrowable(x)`,
     *   the Go error inside a GoError, the exception itself otherwise (every Kotlin exception is a Go `error` whose text is Kotlin's `toString`), nil for null.
     * Null (the default path) for any other value: a Kotlin exception class (it cannot be a GoError, whose constructor is private), an `Any` (the Kotlin object, by design:
     * `GoError: EOF`, its `toString`), a value that Go made. The result is a Go `error` in both cases, so `go vet` takes it as the operand of `%w`.
     */
    private fun errorIntoAny(a: IrExpression, declared: IrType, token: String): (() -> GoExpr?)? {
        if (token.isNotEmpty() || !TypeMapper.isAny(declared)) return null
        val fq = TypeMapper.fqName(a.type.makeNotNull())
        val helper = when (fq) {
            "kotlin.GoError" -> "ErrorOf"
            "kotlin.Throwable", "kotlin.Exception" -> "ErrorOfThrowable"
            else -> return null
        }
        return {
            host.expr(a)?.let { x ->
                when {
                    (x as? Ident)?.name == "nil" -> x
                    helper == "ErrorOf" -> unwrapped(x) ?: rtCall(helper, x, pos = host.pos(a))
                    else -> rtCall(helper, x, pos = host.pos(a))
                }
            }
        }
    }

    /**
     * P-868: the argument [a] for a Go parameter of the type `error` ([type] is `GoErrorValue?`) when it is no `GoError` for the compiler: a value of a Go type that implements `error`
     * is the Go value itself (`errors.Is(err, syscall.ECONNRESET)`), a `GoErrorValue` that may hold a `GoError` is `rt.ErrorOfValue(x)`. Null for a `GoError` and for `null`
     * (the conversion `error`).
     */
    private fun errorValue(a: IrExpression, type: IrType, token: String): (() -> GoExpr?)? {
        if (token != "error" || !TypeMapper.isGoErrorValue(type) || TypeMapper.isNull(a.type) || TypeMapper.isException(a.type)) return null
        val goValue = TypeMapper.goClass(a.type) != null
        return { host.exprAs(a, type)?.let { x -> if (goValue) x else rtCall("ErrorOfValue", x, pos = host.pos(a)) } }
    }

    /**
     * Q186: a Kotlin value whose declared type is the alias of a named Go map / slice / func type (`val h: H`, `gin.H`) that is passed where the Go parameter is not that
     * type (an `any`) is converted to the named Go type, `gin.H(h)`, so that the Go side methods (`MarshalXML`, `MarshalJSON`) are found. The type of the argument has the
     * alias as its abbreviation (or the variable it reads does).
     */
    private fun aliasConverted(go: GoExpr, arg: IrExpression, paramType: IrType, token: String, at: IrElement): GoExpr {
        if (token.isNotEmpty()) return go
        return aliasAsAny(go, arg, paramType, at)
    }

    /**
     * Q186, P-137 (Q201): the value [arg] (Go form [go]) goes where [expected] is an `any`: a value whose declared type is the alias of a named Go map type is converted, `gin.H(h)`;
     * a `List<H>` / `Map<K, H>` is converted element by element, `rt.ConvertAll[gin.H](xs)` / `rt.ConvertValues[gin.H](m)`, so that `H` nested in an `H`, in a list or in a map keeps
     * its Go methods where Go finds it through the interface. [go] unchanged for anything else.
     */
    fun aliasAsAny(go: GoExpr, arg: IrExpression, expected: IrType?, at: IrElement): GoExpr {
        if (expected == null || goAlias(expected) != null) return go
        // converted already (the argument of a Go call went through `exprAs` first; P-343: also into the `any` of a nullable map or list, `rt.MapOrNil(gin.H(h))`)
        if (go is Conversion && go.type is GoType.Named || go is Call && (go.fn as? Selector)?.sel.let { it == "ConvertAll" || it == "ConvertValues" || it == "SliceOrNil" || it == "MapOrNil" || it == "FuncOrNil" }) return go
        val declared = ((arg as? IrGetValue)?.symbol?.owner)?.type
        goAlias(arg.type)?.let { return Conversion(namedType(it), go, host.pos(at)) }
        declared?.let { goAlias(it) }?.let { return Conversion(namedType(it), go, host.pos(at)) }
        // a read-only list / map of aliased values: the slice or the map of the Go named type
        if (!TypeMapper.isAny(expected)) return go
        for (t in listOfNotNull(arg.type, declared)) {
            val simple = t as? org.jetbrains.kotlin.ir.types.IrSimpleType ?: continue
            val fq = simple.classFqName?.asString()
            val args = simple.arguments.map { (it as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type }
            val (fn, element) = when {
                fq == "kotlin.collections.List" && args.size == 1 -> "ConvertAll" to args[0]
                fq == "kotlin.collections.Map" && args.size == 2 -> "ConvertValues" to args[1]
                else -> continue
            }
            val alias = element?.let { goAlias(it) } ?: continue
            return Call(Selector(rt(), fn, host.pos(at)), listOf(go), targs = listOf(namedType(alias)), pos = host.pos(at))
        }
        return go
    }

    private fun namedType(alias: GoNamed): GoType = GoType.Named(host.importPkg(alias.pkg, alias.pkgName.ifEmpty { null }), alias.name)

    /** The Go type that the type annotation `@GoNamedType` of [t] names (the expansion of a stub alias such as `gin.H`), or null. */
    private fun goAlias(t: IrType): GoNamed? {
        val ann = t.annotations.firstOrNull { it.type.classFqName?.asString() == "gokotlin.GoNamedType" } ?: return null
        val callee = ann.symbol.owner
        fun str(name: String) = callee.parameters.indexOfFirst { it.name.asString() == name }.takeIf { it >= 0 }?.let { (ann.arguments.getOrNull(it) as? IrConst)?.value as? String }.orEmpty()
        return GoNamed(str("pkg"), str("name"), str("pkgName")).takeIf { it.pkg.isNotEmpty() && it.name.isNotEmpty() }
    }

    private class GoNamed(val pkg: String, val name: String, val pkgName: String = "")

    private fun convertArgument(arg: GoExpr, token: String, at: IrElement, stub: GoStub, kotlinType: IrType? = null): GoExpr? = when {
        token.startsWith("fn:") -> funcWrapper(arg, token, kotlinType, at, stub)
        token.startsWith("fns:") -> functionsArgument(arg, GoSlices.elementToken(token), kotlinType, at, stub)
        else -> convertPlainArgument(arg, token, at, stub, kotlinType)
    }

    /**
     * P-47: the Go array type of the token `bytes[N]` / `arr[N]` (the `conv` of the stub generator's type mapper, `launcher/src/main/kotlin/StubTypes.kt`); the element of `arr` is the Go type of the Kotlin list's type argument.
     * Null after a diagnostic.
     */
    private fun arrayType(token: String, kotlinType: IrType?, at: IrElement, stub: GoStub): GoType.Array? {
        val n = token.substringAfter('[').substringBefore(']').toLongOrNull() ?: run { host.unsupported(at, "the Go ${stub.name}: a malformed array conversion '$token'"); return null }
        val elem: GoType = if (token.startsWith("bytes[")) GoType.Named(null, "byte") else {
            val arg = ((kotlinType as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.arguments?.singleOrNull() as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type
                ?: run { host.unsupported(at, "the Go ${stub.name}: an array that is not given as a List"); return null }
            host.goType(at, arg) ?: return null
        }
        return GoType.Array(gokotlin.goast.BasicLit.int(n, host.pos(at)), elem, host.pos(at))
    }

    /** One result of a Go function value: its token (`""`, `error`, `bytes`), the Kotlin type of the value and the Go type that Go has. */
    private class FuncResult(val token: String, val go: GoType)

    private val pairFields = listOf("First", "Second", "Third")

    /** P-115: the Go slice of structs by value (`[]Option[T]`) of the Kotlin list [list] of pointers (`[]*Option[T]`); null after a diagnostic. */
    private fun valsType(at: IrElement, list: IrType): GoType? {
        val mapped = host.goType(at, list) as? GoType.Slice ?: run { host.unsupported(at, "a list of Go structs by value that Kotlin does not hold as a slice"); return null }
        val elem = (mapped.elem as? GoType.Pointer)?.elem ?: run { host.unsupported(at, "a list of Go structs by value whose elements Kotlin does not hold as pointers"); return null }
        return GoType.Slice(elem)
    }

    /**
     * P-47: the results of a function value from the result part of its `fn:` token: none for a `Unit` lambda, one, or two / three (a `Pair` / `Triple` in Kotlin, the tokens separated by `;`).
     * Null after a diagnostic.
     */
    private fun funcResults(resultToken: String, kotlinResult: IrType, at: IrElement, stub: GoStub): List<FuncResult>? {
        val tokens = resultToken.split(';')
        // P-314: `(T, error)` that Kotlin has as the `T` of the function and the exception it throws
        if (isThrown(tokens)) {
            if (TypeMapper.isNoResult(kotlinResult)) { host.unsupported(at, "the Go ${stub.name}: the Kotlin function type does not match the Go function type"); return null }
            val value = host.goType(at, kotlinResult) ?: return null
            return listOf(FuncResult("", value), FuncResult("thrown", GoType.Named(null, "error")))
        }
        if (tokens.size == 1 && kotlinResult.isUnit()) return emptyList()
        val parts: List<IrType> = if (tokens.size == 1) listOf(kotlinResult) else
            (kotlinResult as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.arguments?.map { (it as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type ?: return null }?.takeIf { it.size == tokens.size }
                ?: run { host.unsupported(at, "the Go ${stub.name}: the Kotlin function type does not match the Go function type"); return null }
        return tokens.mapIndexed { i, tok ->
            val go = when (tok) {
                "" -> host.goType(at, parts[i]) ?: return null
                "error" -> GoType.Named(null, "error")
                "bytes" -> GoType.Slice(GoType.Named(null, "byte"))
                "vals" -> valsType(at, parts[i]) ?: return null
                // P-110: a struct by value; Kotlin holds the pointer
                "val" -> (host.goType(at, parts[i]) as? GoType.Pointer)?.elem ?: run { host.unsupported(at, "the Go ${stub.name}: a function result that is a Go struct by value that Kotlin does not hold as a pointer"); return null }
                else -> { host.unsupported(at, "the Go ${stub.name}: a function result that has no conversion yet"); return null }
            }
            FuncResult(tok, go)
        }
    }

    // ------------------------------------------------------------ P-304: func values that Go made go back as they are

    /**
     * P-304 (GK-112): the call [e] when it is a func value that Go made: the call of a Go function or method, or the read of a Go field or package variable, whose single
     * result is a Go func type with the `fn:` conversion of P-65 (`optlib.WithHost(h)` of `type Option func(*Config) error`, `client.CheckRedirect`). Null for anything else,
     * also for a call whose value an error check of P-246 has taken already ([ClassHost.preset]).
     */
    fun goFuncProducer(e: IrExpression?): IrCall? {
        val c = e as? IrCall ?: return null
        val callee = c.symbol.owner
        val stub = GoStub.ofFunction(callee) ?: return null
        if (!producedToken(callee, stub).startsWith("fn:") || host.preset(c) != null) return null
        return c
    }

    /** The `fn:` token of the single result of the Go function or getter [callee] ([goFuncProducer]); empty when it has none. */
    private fun producedToken(callee: IrSimpleFunction, stub: GoStub): String {
        val property = callee.correspondingPropertySymbol?.owner
        if (property != null && property.getter !== callee) return ""
        if (stub.recv == "convert" || stub.recv == "operator" || stub.recv == "copy" || stub.asResult) return ""
        if (property == null && stub.results != 1) return ""
        return stub.returns.firstOrNull().orEmpty()
    }

    /**
     * P-304: Go's value of [producer] fits where Go takes the func type of the `fn:` conversion [token] as the Kotlin type [expected]: the same conversion and the same Kotlin
     * function type, so the same Go signature (Kotlin's types are those of Go's). A Go named type and the func literal type of its signature are assignable either way; two named
     * types of one signature are not (Go reports the build error, Q761).
     */
    private fun fits(producer: IrCall, token: String, expected: IrType): Boolean {
        if (!token.startsWith("fn:")) return false
        val stub = GoStub.ofFunction(producer.symbol.owner) ?: return false
        if (producedToken(producer.symbol.owner, stub) != token) return false
        val want = TypeMapper.map(expected.makeNotNull()) ?: return false
        return want == TypeMapper.map(producer.type.makeNotNull())
    }

    /**
     * P-304: the argument [a] of a Go parameter (or the value of a Go field) of the `fn:` conversion [token] and the Kotlin type [expected] when Go made it: a [goFuncProducer] call,
     * or the read of a local that holds one as Go's value ([ClassHost.goFuncLocal], see [goFuncLocalsOf]). The value goes to Go as it is, without the wrapper of [funcWrapper] (and
     * without the reader of [funcReader] before it). Null for anything else: a Kotlin lambda, a function reference, any other function value keep the conversion.
     */
    private fun goMade(a: IrExpression, token: String, expected: IrType): (() -> GoExpr?)? {
        if (!token.startsWith("fn:")) return null
        val producer = goFuncProducer(a)
        if (producer != null && fits(producer, token, expected)) return { call(producer, producer.symbol.owner, raw = true) }
        val read = a as? IrGetValue ?: return null
        val local = host.goFuncLocal(read.symbol.owner) ?: return null
        if (!fits(local, token, expected)) return null
        return { host.valueRead(read, read.symbol.owner) }
    }

    /** P-304: Go's value of the [goFuncProducer] call [producer], the initializer of a local of [goFuncLocalsOf]; null after a diagnostic. */
    fun goFuncValue(producer: IrCall): GoExpr? = call(producer, producer.symbol.owner, raw = true)

    /**
     * P-304: a read of a local of [goFuncLocalsOf] that the codegen of a Go argument did not take ([goMade]), as the Kotlin function value: the reader of P-76 around Go's
     * value [value]. [goFuncLocalsOf] only keeps locals whose every read goes to Go, so this is the net under a read that took another way.
     */
    fun goFuncRead(value: GoExpr, producer: IrCall, kotlinType: IrType, at: IrElement): GoExpr? {
        val stub = GoStub.ofFunction(producer.symbol.owner) ?: return value
        return funcReader(value, producedToken(producer.symbol.owner, stub), kotlinType, at, stub)
    }

    /**
     * P-304: the locals of [body] that hold a func value that Go made as Go's value (`opt := optlib.WithHost("h1")`), by the variable: a `val` initialised by a
     * [goFuncProducer] call (one without an `error` result, which an error check of P-246 may take) and read only as the argument of a Go parameter or the value of a Go
     * field that [fits] it, outside a local class or object (which reads its captured values through fields). Every read is then Go's value itself ([goMade]); a local with
     * any other read keeps the Kotlin function value of P-76.
     */
    fun goFuncLocalsOf(body: IrElement): Map<org.jetbrains.kotlin.ir.symbols.IrSymbol, IrCall> {
        val candidates = HashMap<org.jetbrains.kotlin.ir.symbols.IrSymbol, IrCall>() // lookups only
        body.acceptChildren(object : org.jetbrains.kotlin.ir.visitors.IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: org.jetbrains.kotlin.ir.declarations.IrVariable) {
                val producer = goFuncProducer(declaration.initializer)
                if (producer != null && !declaration.isVar && !declaration.isLateinit && declaration.origin != org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin.FOR_LOOP_VARIABLE &&
                    GoStub.ofFunction(producer.symbol.owner)?.error == false && TypeMapper.map(declaration.type.makeNotNull()) == TypeMapper.map(producer.type.makeNotNull())) candidates[declaration.symbol] = producer
                super.visitVariable(declaration)
            }
        }, null)
        if (candidates.isEmpty()) return emptyMap()
        val passed = HashSet<org.jetbrains.kotlin.ir.symbols.IrSymbol>() // lookups only
        val other = HashSet<org.jetbrains.kotlin.ir.symbols.IrSymbol>() // lookups only
        body.acceptChildren(object : org.jetbrains.kotlin.ir.visitors.IrVisitorVoid() {
            var inClass = 0
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitClass(declaration: IrClass) { inClass++; try { super.visitClass(declaration) } finally { inClass-- } }
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol in candidates) other += expression.symbol }
            override fun visitSetValue(expression: org.jetbrains.kotlin.ir.expressions.IrSetValue) { other += expression.symbol; super.visitSetValue(expression) }
            /** [a] is a read of a candidate that goes to Go as it is: counted, not visited further. */
            fun goes(a: IrExpression?, token: String, expected: IrType): Boolean {
                val read = a as? IrGetValue ?: return false
                val producer = candidates[read.symbol] ?: return false
                if (inClass > 0 || !fits(producer, token, expected)) return false
                passed += read.symbol
                return true
            }
            override fun visitCall(expression: IrCall) {
                val callee = expression.symbol.owner
                val stub = GoStub.ofFunction(callee)
                if (stub == null) { super.visitCall(expression); return }
                val property = callee.correspondingPropertySymbol?.owner
                // the value of a Go field write ([write])
                if (property != null && property.setter === callee) {
                    val value = expression.arguments.lastOrNull()
                    if (goes(value, stub.returns.firstOrNull().orEmpty(), callee.parameters.last().type)) { expression.arguments.dropLast(1).forEach { it?.accept(this, null) }; return }
                    super.visitCall(expression); return
                }
                // the arguments as [arguments] sees them
                val subst = substitution(expression, callee)
                var position = 0
                for ((i, param) in callee.parameters.withIndex()) {
                    val a = expression.arguments.getOrNull(i)
                    if (param.kind != IrParameterKind.Regular) { a?.accept(this, null); continue }
                    val token = stub.params.getOrNull(position++).orEmpty()
                    val elem = param.varargElementType
                    if (elem == null) {
                        if (!goes(a, token, if (subst.isEmpty()) param.type else param.type.substitute(subst))) a?.accept(this, null)
                    } else if (a is IrVararg && a.elements.none { it is IrSpreadElement }) {
                        val t = if (subst.isEmpty()) elem else elem.substitute(subst)
                        for (e in a.elements) if (!goes(e as? IrExpression, token, t)) e.accept(this, null)
                    } else a?.accept(this, null)
                }
            }
        }, null)
        val out = HashMap<org.jetbrains.kotlin.ir.symbols.IrSymbol, IrCall>() // lookups only
        for ((symbol, producer) in candidates) if (symbol in passed && symbol !in other) out[symbol] = producer
        return out
    }

    /**
     * P-287: the lambda of [a] when it is written at the place and Go takes it through the `fn:` conversion [token] whose only conversion is `error` (a parameter, the single
     * result): it is generated as the Go func literal of Go's signature itself ([ClassHost.goFuncLit]), `func(path string, d fs.DirEntry, err error) error { ... }`, without the
     * wrapper of [funcWrapper]. P-314: also the results `(T, error)` of a named func type that Kotlin has as `(...) -> T` (the result part `;thrown`, `jwt.Keyfunc`):
     * `func(t *jwt.Token) (any, error) { ... }`. Null for anything else: a function value, a lambda with a receiver, a `suspend` or generic one, a `try` in its body (the closures
     * and handlers of S4-02 / P-246 store and return the Kotlin value), a lambda that returns `Nothing` or `Unit` for a `(T, error)` type, Go results that are several otherwise
     * (a `Pair`) or a parameter that is a `[]byte` or a struct by value; those keep the wrapper.
     */
    private fun directLambda(a: IrExpression?, token: String): IrSimpleFunction? {
        if (a !is org.jetbrains.kotlin.ir.expressions.IrFunctionExpression || !token.startsWith("fn:")) return null
        val f = a.function
        val (params, result) = funcTokens(token, f.parameters.size)
        if (params.any { it != "" && it != "error" }) return null
        if (isThrown(result)) {
            // the Go func literal needs the Go type of the value; a lambda that cannot return one (`{ throw e }` is `() -> Nothing`) keeps the wrapper, which has it from the alias
            if (TypeMapper.isNoResult(f.returnType)) return null
        } else if (result.any { it != "" && it != "error" } || result.size > 1) return null
        if (f.typeParameters.isNotEmpty() || f.isSuspend || f.parameters.any { it.kind != IrParameterKind.Regular } || f.parameters.size != params.size) return null
        val body = f.body as? org.jetbrains.kotlin.ir.expressions.IrBlockBody ?: return null
        var hasTry = false
        body.acceptChildren(object : org.jetbrains.kotlin.ir.visitors.IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!hasTry) element.acceptChildren(this, null) }
            override fun visitTry(aTry: org.jetbrains.kotlin.ir.expressions.IrTry) { hasTry = true }
        }, null)
        return if (hasTry) null else f
    }

    /**
     * The parameter tokens and the result tokens of the `fn:` token [token] of a function with [arity] parameters: the parameter part of one parameter without a conversion
     * is empty like that of none (as in [funcWrapper]); an empty result part is no result or one without a conversion, which the caller tells by the Kotlin result type.
     */
    private fun funcTokens(token: String, arity: Int): Pair<List<String>, List<String>> {
        val params = token.removePrefix("fn:").substringBefore('>').let { if (arity == 0) emptyList() else it.split(';') }
        val results = token.substringAfter('>').let { if (it.isEmpty()) emptyList() else it.split(';') }
        return params to results
    }

    /**
     * P-314: the result tokens [results] of a `fn:` token are `(T, error)` of a named func type that Kotlin has as `(...) -> T`: the value without a conversion and the error
     * that the Kotlin function throws (`;thrown`, the stub generator's `funcAliasConv`), not the `Pair` of an unnamed `func() (T, error)` (`;error`).
     */
    private fun isThrown(results: List<String>): Boolean = results.size == 2 && results[0] == "" && results[1] == "thrown"

    /** P-287: the lambda [f] ([directLambda]) as the Go func literal of the `fn:` token [token]; null after a diagnostic. */
    private fun goLambda(f: IrSimpleFunction, token: String): GoExpr? {
        val (params, results) = funcTokens(token, f.parameters.size)
        return host.goFuncLit(f, params, if (isThrown(results)) "thrown" else results.singleOrNull().orEmpty())
    }

    /**
     * P-65: a Kotlin lambda (or function value) where Go takes a function whose signature Kotlin's function type does not have: the parameters that Go passes (`error`, `[]byte`) become
     * the Kotlin values and the result becomes an `error` again. The token `fn:<params>><result>` is the `funcConv` of the stub generator's type mapper (`launcher/src/main/kotlin/StubTypes.kt`).
     *
     * ```go
     * client.CheckRedirect = func(p0 *http.Request, p1 []*http.Request) error { return rt.ErrorOf(<lambda>(p0, p1)) }
     * ```
     * A lambda that is written at the place is called in the wrapper as it is; a function value of another shape is evaluated once, and a null one stays `nil`.
     */
    private fun funcWrapper(arg: GoExpr, token: String, kotlinType: IrType?, at: IrElement, stub: GoStub, bare: Boolean = false): GoExpr? {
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
                // P-110: Go passes the struct by value, the lambda takes the pointer that Kotlin holds: `&p0`
                "val" -> (host.goType(at, kt) as? GoType.Pointer)?.elem ?: run { host.unsupported(at, "call of the Go ${stub.name}: a function parameter that is a Go struct by value that Kotlin does not hold as a pointer"); return null }
                else -> { host.unsupported(at, "call of the Go ${stub.name}: a function parameter that has no conversion yet"); return null }
            }
            goParams += gokotlin.goast.Param(name, goType)
            values += when (tokens[i]) { "error" -> rtCall("WrapError", Ident(name, p), pos = p); "bytes" -> rtCall("Int8s", Ident(name, p), pos = p); "val" -> Unary("&", Ident(name, p), p); else -> Ident(name, p) }
        }
        val results = funcResults(resultToken, kotlinResult, at, stub) ?: return null
        val kotlinSig = gokotlin.goast.Signature(kotlinParams.map { gokotlin.goast.Param(null, host.goType(at, it) ?: return null) }, if (unit) emptyList() else listOf(gokotlin.goast.Param(null, host.goType(at, kotlinResult) ?: return null)))
        fun wrapper(f: GoExpr): GoExpr {
            val call = Call(f, values, pos = p)
            fun back(x: GoExpr, r: FuncResult): GoExpr = when (r.token) { "error" -> rtCall("ErrorOf", x, pos = p); "bytes" -> rtCall("Bytes", x, pos = p); "vals" -> rtCall("DerefAll", x, pos = p); "val" -> Star(x, p); else -> x }
            val body: List<GoStmt> = when (results.size) {
                0 -> listOf(gokotlin.goast.ExprStmt(call, p))
                1 -> listOf(gokotlin.goast.Return(listOf(back(call, results[0])), p))
                // a `Pair` / `Triple` that the lambda returns: its values are the results of the Go function
                else -> listOf(Assign(listOf(Ident("_t1", p)), ":=", listOf(call), p), gokotlin.goast.Return(results.mapIndexed { i, r -> back(Selector(Ident("_t1", p), pairFields[i], p), r) }, p))
            }
            // P-314: a Go function `(T, error)` of a named func type whose Kotlin function returns the `T`: the value and a nil error, an exception that it throws is the error, a
            // GoError its Go error (`rt.CaughtValue`); the value result stays the zero value then and is named `_`
            if (results.size == 2 && results[1].token == "thrown") {
                val taken = gokotlin.goast.ScopeNames.of(listOf(f)) + goParams.mapNotNull { it.name }
                val name = generateSequence(0) { it + 1 }.map { if (it == 0) "err" else "err_$it" }.first { it !in taken }
                val caught = gokotlin.goast.Defer(Call(Selector(rt(), "CaughtValue", p), listOf(Unary("&", Ident(name, p), p)), pos = p), p)
                val ret = gokotlin.goast.Return(listOf(back(call, results[0]), Ident("nil", p)), p)
                return gokotlin.goast.FuncLit(gokotlin.goast.Signature(goParams, listOf(gokotlin.goast.Param("_", results[0].go), gokotlin.goast.Param(name, results[1].go))), gokotlin.goast.Block(listOf(caught, ret), p), p)
            }
            // P-287: a Go function whose only result is an `error` gets the exception that the Kotlin function throws as that error (`rt.Caught`, S5-08's rule); the result is named for it
            if (results.size == 1 && results[0].token == "error") {
                val taken = gokotlin.goast.ScopeNames.of(listOf(f)) + goParams.mapNotNull { it.name }
                val name = generateSequence(0) { it + 1 }.map { if (it == 0) "result" else "result_$it" }.first { it !in taken }
                val caught = gokotlin.goast.Defer(Call(Selector(rt(), "Caught", p), listOf(Unary("&", Ident(name, p), p)), pos = p), p)
                return gokotlin.goast.FuncLit(gokotlin.goast.Signature(goParams, listOf(gokotlin.goast.Param(name, results[0].go))), gokotlin.goast.Block(listOf(caught) + body, p), p)
            }
            return gokotlin.goast.FuncLit(gokotlin.goast.Signature(goParams, results.map { gokotlin.goast.Param(null, it.go) }), gokotlin.goast.Block(body, p), p)
        }
        val nullable = ft.isMarkedNullable()
        return when {
            arg is Ident && arg.name == "nil" -> arg
            arg is gokotlin.goast.FuncLit -> directCallback(arg, goParams, tokens, results.map { it.token to it.go }, p) ?: wrapper(arg)
            arg is Ident && (!nullable || bare) -> wrapper(arg)
            else -> {
                val f = "f"
                val goSig = (wrapper(Ident(f, p)) as gokotlin.goast.FuncLit).sig.let { s -> s.copy(results = s.results.map { it.copy(name = null) }) }
                val stmts = ArrayList<GoStmt>()
                if (nullable) stmts += gokotlin.goast.If(null, gokotlin.goast.Binary("==", Ident(f, p), Ident("nil", p), p), gokotlin.goast.Block(listOf(gokotlin.goast.Return(listOf(Ident("nil", p)), p)), p), null, p)
                stmts += gokotlin.goast.Return(listOf(wrapper(Ident(f, p))), p)
                Call(gokotlin.goast.FuncLit(gokotlin.goast.Signature(listOf(gokotlin.goast.Param(f, GoType.Func(kotlinSig))), listOf(gokotlin.goast.Param(null, GoType.Func(goSig)))), gokotlin.goast.Block(stmts, p), p), listOf(arg), pos = p)
            }
        }
    }

    /**
     * P-543 (PH-013): the lambda [lit] itself as the Go function when only its parameters differ: `func(e gpucontext.KeyEvent) { ... e.Key ... }`, not a literal that calls a literal. A struct
     * that the body only selects from (`e.Key`, `e.Mods()`) is the parameter under the lambda's name: Go reads a field and calls a method of the variable as it does through a pointer
     * to it. Otherwise the Kotlin value is a local: `func(p0 T) { e := &p0; ... }`. Null when a result needs a conversion.
     */
    private fun directCallback(lit: gokotlin.goast.FuncLit, goParams: List<gokotlin.goast.Param>, tokens: List<String>, results: List<Pair<String, GoType>>, p: gokotlin.goast.SourcePos?): GoExpr? {
        val own = lit.sig
        if (own.variadic || own.params.size != goParams.size || own.results.size != results.size || own.results.any { it.name != null }) return null
        if (results.indices.any { i -> results[i].first != "" || !sameType(own.results[i].type, results[i].second) }) return null
        if (goParams.indices.any { tokens[it] == "" && !sameType(own.params[it].type, goParams[it].type) }) return null
        val taken = gokotlin.goast.ScopeNames.of(listOf(lit)).toMutableSet()
        own.params.forEach { q -> q.name?.let { taken += it } }
        val locals = ArrayList<GoStmt>()
        val params = goParams.mapIndexed { i, g ->
            val name = own.params[i].name ?: "_"
            when {
                name == "_" || tokens[i] == "" -> g.copy(name = name)
                tokens[i] == "val" && GoTidy.onlySelected(lit.body, name) -> g.copy(name = name)
                else -> {
                    val fresh = generateSequence(i) { it + 1 }.map { "p$it" }.first { taken.add(it) }
                    val x = Ident(fresh, p)
                    locals += Assign(listOf(Ident(name, p)), ":=", listOf(when (tokens[i]) { "error" -> rtCall("WrapError", x, pos = p); "bytes" -> rtCall("Int8s", x, pos = p); else -> Unary("&", x, p) }), p)
                    g.copy(name = fresh)
                }
            }
        }
        return lit.copy(sig = own.copy(params = params, results = results.map { gokotlin.goast.Param(null, it.second) }), body = lit.body.copy(stmts = locals + lit.body.stmts))
    }

    private fun sameType(a: GoType, b: GoType): Boolean = a == b || gokotlin.goast.Printer().print(a) == gokotlin.goast.Printer().print(b)

    /**
     * P-76: a Go function value that is read (`client.checkRedirect`) as the Kotlin lambda of the declared type, the inverse of [funcWrapper]: the Kotlin values that the lambda gets become what
     * Go takes (`rt.ErrorOf`, `rt.Bytes`), the result of Go becomes the Kotlin one (an `error` is a `GoError?` that is returned, not thrown). A nil function is `null` when the Kotlin type is nullable.
     *
     * ```go
     * func(f func(*http.Request, []*http.Request) error) func(*http.Request, []*http.Request) rt.GoError { if f == nil { return nil }; return func(p0 *http.Request, p1 []*http.Request) rt.GoError { return rt.WrapError(f(p0, p1)) } }(client.CheckRedirect)
     * ```
     */
    private fun funcReader(value: GoExpr, token: String, kotlinType: IrType, at: IrElement, stub: GoStub): GoExpr? {
        val p = host.pos(at)
        val ft = kotlinType as? org.jetbrains.kotlin.ir.types.IrSimpleType
        val types = ft?.arguments?.map { (it as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type }
        if (ft == null || types == null || types.isEmpty() || types.any { it == null }) { host.unsupported(at, "the Go ${stub.name} is read as a function value of a type that has no conversion to Kotlin yet"); return null }
        val kotlinParams = types.dropLast(1).map { it!! }
        val kotlinResult = types.last()!!
        val unit = kotlinResult.isUnit()
        val tokens = token.removePrefix("fn:").substringBefore('>').let { if (kotlinParams.isEmpty()) emptyList() else it.split(';') }
        val resultToken = token.substringAfter('>')
        if (tokens.size != kotlinParams.size) { host.unsupported(at, "the Go ${stub.name}: the Kotlin function type does not match the Go function type"); return null }
        val f = "f"
        val goParams = ArrayList<gokotlin.goast.Param>()
        val kotlinParamList = ArrayList<gokotlin.goast.Param>()
        val args = ArrayList<GoExpr>()
        for ((i, kt) in kotlinParams.withIndex()) {
            val name = "p$i"
            val kotlinGo = host.goType(at, kt) ?: return null
            val goType = when (tokens[i]) {
                "" -> kotlinGo
                "error" -> GoType.Named(null, "error")
                "bytes" -> GoType.Slice(GoType.Named(null, "byte"))
                "val" -> (kotlinGo as? GoType.Pointer)?.elem ?: run { host.unsupported(at, "the Go ${stub.name}: a function parameter that is a Go struct by value that Kotlin does not hold as a pointer"); return null }
                else -> { host.unsupported(at, "the Go ${stub.name}: a function parameter that has no conversion yet"); return null }
            }
            goParams += gokotlin.goast.Param(null, goType)
            kotlinParamList += gokotlin.goast.Param(name, kotlinGo)
            args += when (tokens[i]) { "error" -> rtCall("ErrorOf", Ident(name, p), pos = p); "bytes" -> rtCall("Bytes", Ident(name, p), pos = p); "val" -> Star(Ident(name, p), p); else -> Ident(name, p) }
        }
        val results = funcResults(resultToken, kotlinResult, at, stub) ?: return null
        val kotlinResultType = if (unit) null else host.goType(at, kotlinResult) ?: return null
        val call = Call(Ident(f, p), args, pos = p)
        fun forward(x: GoExpr, r: FuncResult): GoExpr = when (r.token) { "error" -> rtCall("WrapError", x, pos = p); "bytes" -> rtCall("Int8s", x, pos = p); "val" -> rtCall("Ptr", x, pos = p); else -> x }
        val body: List<GoStmt> = when {
            results.isEmpty() -> listOf(gokotlin.goast.ExprStmt(call, p))
            results.size == 1 -> listOf(gokotlin.goast.Return(listOf(forward(call, results[0])), p))
            // P-314: `(T, error)` of a named func type that Kotlin has as `(...) -> T`: a non-nil error is thrown, as for the call of a Go function
            results.size == 2 && results[1].token == "thrown" -> listOf(gokotlin.goast.Return(listOf(forward(rtCall("Must", call, pos = p), results[0])), p))
            else -> {
                // the values of Go's results are the fields of the `Pair` / `Triple` that Kotlin has
                val names = results.indices.map { "_t${it + 1}" }
                val pair = (kotlinResultType as? GoType.Pointer)?.elem ?: return null
                listOf(Assign(names.map { Ident(it, p) }, ":=", listOf(call), p),
                    gokotlin.goast.Return(listOf(Unary("&", CompositeLit(pair, results.mapIndexed { i, r -> gokotlin.goast.KeyValue(Ident(pairFields[i], p), forward(Ident(names[i], p), r), p, field = true) }, p), p)), p))
            }
        }
        val kotlinSig = gokotlin.goast.Signature(kotlinParamList, kotlinResultType?.let { listOf(gokotlin.goast.Param(null, it)) } ?: emptyList())
        val lit = gokotlin.goast.FuncLit(kotlinSig, gokotlin.goast.Block(body, p), p)
        val stmts = ArrayList<GoStmt>()
        if (ft.isMarkedNullable()) stmts += gokotlin.goast.If(null, gokotlin.goast.Binary("==", Ident(f, p), Ident("nil", p), p), gokotlin.goast.Block(listOf(gokotlin.goast.Return(listOf(Ident("nil", p)), p)), p), null, p)
        stmts += gokotlin.goast.Return(listOf(lit), p)
        val goSig = gokotlin.goast.Signature(goParams, results.map { gokotlin.goast.Param(null, it.go) })
        val outer = gokotlin.goast.Signature(listOf(gokotlin.goast.Param(f, GoType.Func(goSig))), listOf(gokotlin.goast.Param(null, GoType.Func(kotlinSig.let { s -> gokotlin.goast.Signature(s.params.map { gokotlin.goast.Param(null, it.type) }, s.results) }))))
        return Call(gokotlin.goast.FuncLit(outer, gokotlin.goast.Block(stmts, p), p), listOf(value), pos = p)
    }

    private fun convertPlainArgument(arg: GoExpr, token: String, at: IrElement, stub: GoStub, kotlinType: IrType? = null): GoExpr? = when {
        token.startsWith("bytes[") -> arrayType(token, kotlinType, at, stub)?.let { Conversion(it, bytesOf(arg, host.pos(at)), host.pos(at)) }
        token.startsWith("arr[") -> arrayType(token, kotlinType, at, stub)?.let { Conversion(it, arg, host.pos(at)) }
        else -> convertPlainToken(arg, token, at, stub)
    }

    /** P-443: a Kotlin list of functions as the Go `[]func(...)`: each one in the wrapper of [funcWrapper], `rt.ConvertEach(xs, func(f ...) ... { return ... })`. */
    private fun functionsArgument(arg: GoExpr, token: String, list: IrType?, at: IrElement, stub: GoStub): GoExpr? {
        if (arg is Ident && arg.name == "nil") return arg
        val element = listElement(list) ?: run { host.unsupported(at, "the Go ${stub.name}: a slice of functions that is not given as a List"); return null }
        val p = host.pos(at)
        val wrapped = funcWrapper(Ident("f", p), token, element, at, stub, bare = true) as? gokotlin.goast.FuncLit ?: return null
        return convertEach(arg, host.goType(at, element) ?: return null, GoType.Func(unnamed(wrapped.sig)), wrapped, element.isMarkedNullable(), p)
    }

    /** P-443: the Go `[]func(...)` [value] as the Kotlin list of functions, the inverse of [functionsArgument]. */
    private fun functionsResult(value: GoExpr, token: String, list: IrType, at: IrElement, stub: GoStub): GoExpr? {
        val element = listElement(list) ?: run { host.unsupported(at, "the Go ${stub.name}: a slice of functions that Kotlin does not hold as a List"); return null }
        val p = host.pos(at)
        val reader = funcReader(Ident("f", p), token, element, at, stub) as? Call ?: return null
        return Call(Selector(rt(), "ConvertEach"), listOf(value, reader.fn), pos = p)
    }

    private fun convertEach(list: GoExpr, from: GoType, to: GoType, body: GoExpr, nullable: Boolean, p: gokotlin.goast.SourcePos?): GoExpr {
        val stmts = ArrayList<GoStmt>()
        if (nullable) stmts += gokotlin.goast.If(null, gokotlin.goast.Binary("==", Ident("f", p), Ident("nil", p), p), gokotlin.goast.Block(listOf(gokotlin.goast.Return(listOf(Ident("nil", p)), p)), p), null, p)
        stmts += gokotlin.goast.Return(listOf(body), p)
        val each = gokotlin.goast.FuncLit(gokotlin.goast.Signature(listOf(gokotlin.goast.Param("f", from)), listOf(gokotlin.goast.Param(null, to))), gokotlin.goast.Block(stmts, p), p)
        return Call(Selector(rt(), "ConvertEach"), listOf(list, each), pos = p)
    }

    private fun unnamed(sig: gokotlin.goast.Signature) = gokotlin.goast.Signature(sig.params.map { gokotlin.goast.Param(null, it.type) }, sig.results.map { gokotlin.goast.Param(null, it.type) })

    private fun listElement(t: IrType?): IrType? = ((t as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.arguments?.singleOrNull() as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type

    private fun convertPlainToken(arg: GoExpr, token: String, at: IrElement, stub: GoStub): GoExpr? = when (token) {
        "" -> arg
        // `errors.Is(e, io.eof)`: the `error` that Go gave is the Go value again, not the wrapper of the wrapper
        "error" -> unwrapped(arg) ?: rtCall("ErrorOf", arg, pos = host.pos(at))
        // `*rt.Ptr(x)` is `x`: a struct that a call returned is passed on by value
        "val" -> ((arg as? Call)?.takeIf { (it.fn as? Selector)?.sel == "Ptr" && it.args.size == 1 && (((it.fn as Selector).x as? Ident)?.name == rt().name) }?.args?.single())
            ?: (arg as? Unary)?.takeIf { it.op == "&" && it.x is gokotlin.goast.CompositeLit }?.x // `Opt{}`, not `*&Opt{}` (P-443)
            ?: Star(arg, host.pos(at))
        "bytes" -> bytesOf(arg, host.pos(at))
        "bytes2" -> rtCall("BytesList", arg, pos = host.pos(at))
        "errors" -> rtCall("ConvertEach", arg, Selector(rt(), "ErrorOf"), pos = host.pos(at)) // P-443
        "vals" -> rtCall("DerefAll", arg, pos = host.pos(at)) // P-115: `[]*Option[T]` that Kotlin holds is the `[]Option[T]` that Go takes
        "seq2" -> rtCall("PairsToSeq2", arg, pos = host.pos(at)) // P-80: a `Sequence<Pair<K, V>>` is the `iter.Seq2[K, V]` that Go takes
        "seqvals" -> rtCall("SeqDerefs", arg, pos = host.pos(at)) // P-131: a `Sequence<Point>` (`iter.Seq[*Point]`) is the `iter.Seq[Point]` that Go takes
        "seqbytes" -> rtCall("SeqBytes", arg, pos = host.pos(at))
        // P-452: a map that Go gave (`lst.Fill(s.Items)`) is passed as it is, a write that Go does to it is a write to the field
        "mapvals" -> (arg as? Call)?.takeIf { it.isRt("PtrValues") }?.args?.singleOrNull() ?: rtCall("DerefValues", arg, pos = host.pos(at)) // P-429: a `Map<String, Stat>` (`map[string]*Stat`) is the `map[string]Stat` that Go takes
        "!" -> { host.unsupported(at, "call of the Go ${stub.name}: a parameter type that has no conversion to Kotlin yet (the bind data is in the stub)"); null }
        else -> if (token.startsWith("!") || token.startsWith(PTR)) { host.unsupported(at, "call of the Go ${stub.name}: ${bangReason(token)}"); null }
            // P-429: a `List<UInt>` (`[]uint`) is the `[]uint32` that Go takes, each element converted
            else if (token.startsWith("nums:")) Call(Selector(rt(), "ConvertNums"), listOf(arg), targs = listOf(GoType.Named(null, token.removePrefix("nums:"))), pos = host.pos(at))
            else Conversion(GoType.Named(null, token), arg, host.pos(at))
    }

    /**
     * P-47: why a value of a precise token is reported: `!?time.Time` (a type of a package that is not bound), and `ptr:int32` as a parameter (P-442): Go may write through the
     * pointer (`atomic.AddInt32`), and a write into the converted copy would be lost.
     */
    private fun bangReason(token: String): String = if (token.startsWith("!?")) token.removePrefix("!?").let { "the Go type $it is held by value but ${GoStub.whyUnbound(it, "add the package to `bind.extra` in gokt.yaml, or import it as go.<path> so that it is bound")}" } else "a pointer to the Go ${token.removePrefix(PTR)} has no Kotlin form (`Int?` is a `*int`, a different Go type, and Kotlin cannot take the address of a variable); use the typed values of sync/atomic (`atomic.Int32`) or a Go struct that holds the number"

    /** The Go `[]byte` of the Kotlin bytes [arg]: `[]byte(s)` for `s.encodeToByteArray()`, `x` for `rt.Int8s(x)` (a result that goes straight into a parameter), else `rt.Bytes(arg)`. */
    fun bytesOf(arg: GoExpr, p: gokotlin.goast.SourcePos?): GoExpr {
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

    /**
     * P-47: a Go array result as the list of Kotlin, a copy: the array is bound to a temporary (a result is not addressable) and sliced.
     *
     * ```go
     * func() []int8 { _t1 := sha256.Sum256(b); return rt.Int8s(_t1[:]) }()
     * ```
     */
    private fun arrayResult(value: GoExpr, token: String, kotlinType: IrType, at: IrElement): GoExpr? {
        val p = host.pos(at)
        val slice = Slice(Ident("_t1", p), pos = p)
        val sliced = if (token.startsWith("bytes[")) rtCall("Int8s", slice, pos = p) else slice
        val listType = host.goType(at, kotlinType) ?: return null
        val body = listOf(Assign(listOf(Ident("_t1", p)), ":=", listOf(value), p), gokotlin.goast.Return(listOf(sliced), p))
        return Call(gokotlin.goast.FuncLit(gokotlin.goast.Signature(emptyList(), listOf(gokotlin.goast.Param(null, listType))), gokotlin.goast.Block(body, p), p), emptyList(), pos = p)
    }

    /** P-429: the Go `[]uint32` [value] as the `List<UInt>` of Kotlin (`[]uint`): `rt.ConvertNums[uint](value)`, a copy; null after a diagnostic. */
    private fun numsResult(value: GoExpr, kotlinType: IrType, at: IrElement): GoExpr? {
        val elem = (host.goType(at, kotlinType) as? GoType.Slice)?.elem ?: run { host.unsupported(at, "a Go integer slice that Kotlin does not hold as a slice"); return null }
        return Call(Selector(rt(), "ConvertNums"), listOf(value), targs = listOf(elem), pos = host.pos(at))
    }

    private fun convertResult(value: GoExpr, token: String, kotlinType: IrType, at: IrElement, stub: GoStub): GoExpr? = when {
        token.startsWith("bytes[") || token.startsWith("arr[") -> arrayResult(value, token, kotlinType, at)
        token.startsWith("fns:") -> functionsResult(value, GoSlices.elementToken(token), kotlinType, at, stub)
        else -> convertPlainResult(value, token, kotlinType, at, stub)
    }

    private fun convertPlainResult(value: GoExpr, token: String, kotlinType: IrType, at: IrElement, stub: GoStub): GoExpr? = when (token) {
        "" -> value
        "val" -> rtCall("Ptr", value, pos = host.pos(at))
        "bytes" -> rtCall("Int8s", value, pos = host.pos(at))
        "bytes2" -> rtCall("Int8sList", value, pos = host.pos(at))
        "errors" -> rtCall("ConvertEach", value, Selector(rt(), "WrapError"), pos = host.pos(at)) // P-443
        "vals" -> rtCall("PtrAll", value, pos = host.pos(at)) // P-115: the `[]Option[T]` of Go is the list of pointers that Kotlin holds
        "seq2" -> rtCall("Seq2ToPairs", value, pos = host.pos(at)) // P-80: the `iter.Seq2[K, V]` of Go is a `Sequence<Pair<K, V>>`
        "seqvals" -> rtCall("SeqPtrs", value, pos = host.pos(at)) // P-131: the `iter.Seq[Point]` of Go is the `Sequence<Point>` (`iter.Seq[*Point]`) that Kotlin holds
        "seqbytes" -> rtCall("SeqInt8s", value, pos = host.pos(at))
        "mapvals" -> rtCall("PtrValues", value, pos = host.pos(at)) // P-429: the `map[string]Stat` of Go is the `Map<String, Stat>` (`map[string]*Stat`) that Kotlin holds
        "error" -> rtCall("WrapError", value, pos = host.pos(at))
        "!" -> { host.unsupported(at, "call of the Go ${stub.name}: a result type that has no conversion to Kotlin yet (the bind data is in the stub)"); null }
        // P-442: a Go `*uint32` is read as the `UInt?` (`*uint`) of a copy, nil stays nil
        else -> if (token.startsWith(PTR)) TypeMapper.boxedElem(kotlinType)?.let { Call(Selector(rt(), "ConvertPtr", host.pos(at)), listOf(value), targs = listOf(it), pos = host.pos(at)) }
            else if (token.startsWith("!")) { host.unsupported(at, "call of the Go ${stub.name}: ${bangReason(token)}"); null } else if (token.startsWith("fn:")) funcReader(value, token, kotlinType, at, stub) else if (token.startsWith("nums:")) numsResult(value, kotlinType, at) else host.goType(at, kotlinType)?.let { Conversion(it, value, host.pos(at)) }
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
        // P-47: the `fResult` twin returns the `Result` of that tuple: the failure is the `error`, the success the tuple
        val resultType = c.type as? org.jetbrains.kotlin.ir.types.IrSimpleType
        val tupleType = if (stub.asResult) (resultType?.arguments?.singleOrNull() as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type ?: return null else c.type
        val tuple = host.goType(c, tupleType) as? GoType.Pointer ?: run { host.unsupported(c, "call of the Go ${stub.name}: its result is no tuple"); return null }
        val parts = (tupleType as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.arguments?.map { (it as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type ?: return null } ?: return null
        val fields = listOf("First", "Second", "Third")
        val names = (1..stub.results).map { "_t$it" }
        val body = ArrayList<GoStmt>()
        body += Assign((names + if (stub.error) listOf("_err") else emptyList()).map { Ident(it, p) }, ":=", listOf(goCall), p)
        if (stub.error && !stub.asResult) body += check("_err", c)
        val result = host.goType(c, c.type) ?: return null
        if (stub.asResult) body += gokotlin.goast.If(null, gokotlin.goast.Binary("!=", Ident("_err", p), Ident("nil", p), p), gokotlin.goast.Block(listOf(gokotlin.goast.Return(listOf(Call(Selector(rt(), "ResultFailureOf"), listOf(Ident("_err", p)), targs = listOf(tuple), pos = p)), p)), p), null, p)
        val callee = c.symbol.owner
        val elts = names.indices.map { i ->
            val value = convertResult(nonNull(Ident(names[i], p), i, callee, stub, p), stub.returns.getOrNull(i).orEmpty(), parts[i], c, stub) ?: return null
            gokotlin.goast.KeyValue(Ident(fields[i], p), orEmpty(value, parts[i], p), p, field = true)
        }
        val value = Unary("&", CompositeLit(tuple.elem, elts, p), p)
        body += gokotlin.goast.Return(listOf(if (stub.asResult) rtCall("ResultSuccess", value, pos = p) else value), p)
        return Call(gokotlin.goast.FuncLit(gokotlin.goast.Signature(emptyList(), listOf(gokotlin.goast.Param(null, result))), gokotlin.goast.Block(body, p), p), emptyList(), pos = p)
    }

    /**
     * P-341 (Q798, ADR-0054): the Go call [goCall] of a method that may hand over data together with `io.EOF` as
     * `rt.EOFLater(goCall)`, which drops that `io.EOF` (the next call returns it alone), so `rt.Must` / `rt.ResultOf` / an error check keep the data; any other call as it is.
     * The methods are known by their Go name and Kotlin signature ([EOF_LATER]), on any receiver (a Go interface, a struct, a promoted method), never a package function.
     */
    private fun eofLater(goCall: Call, callee: IrSimpleFunction, stub: GoStub): Call {
        if (!stub.error || stub.results != 1 || stub.recv !in EOF_LATER_RECEIVERS) return goCall
        val result = if (stub.asResult) ((callee.returnType as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.arguments?.singleOrNull() as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type else callee.returnType
        val params = callee.parameters.filter { it.kind == IrParameterKind.Regular }.map { it.type }
        if (!hasEofLaterShape(stub.name, params.map { it.classFqName?.asString() to it.isMarkedNullable() }, result?.classFqName?.asString() to (result?.isMarkedNullable() == true))) return goCall
        return Call(Selector(rt(), "EOFLater"), listOf(goCall), pos = goCall.pos)
    }

    /**
     * P-346 (Q799): a Go value [value] that becomes the component [type] of a `Pair` / `Triple` (or the value of a `Result`): `rt.OrEmpty(value)` /
     * `rt.OrEmptyMap(value)` when [type] is a non-null array, list, map or set, whose nil would read as `null` once the component is widened (the components of
     * a tuple are not followed by [GoNilReads]); [value] itself otherwise.
     */
    private fun orEmpty(value: GoExpr, type: org.jetbrains.kotlin.ir.types.IrType, p: gokotlin.goast.SourcePos?): GoExpr =
        if (GoNilReads.nilShaped(type)) rtCall(if (GoNilReads.isMap(type)) "OrEmptyMap" else "OrEmpty", value, pos = p) else value

    /** The component types of the tuple that the Go call [c] returns (inside the `Result` of an `fResult` twin); null when it returns none. */
    private fun tupleParts(c: IrCall, stub: GoStub): List<org.jetbrains.kotlin.ir.types.IrType>? {
        val resultType = c.type as? org.jetbrains.kotlin.ir.types.IrSimpleType ?: return null
        val tupleType = if (stub.asResult) (resultType.arguments.singleOrNull() as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type ?: return null else resultType
        return (tupleType as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.arguments?.map { (it as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type ?: return null }
    }

    /** The call [call] with its results as Kotlin has them: the `error` thrown (or returned as a `Result`), several values a `Pair` / `Triple`, conversions. */
    private fun results(c: IrCall, callee: IrSimpleFunction, stub: GoStub, call: Call, raw: Boolean = false): GoExpr? {
        val p = host.pos(c)
        val n = stub.results
        val goCall = eofLater(call, callee, stub)
        val conv = stub.returns
        // P-160: a tuple with a value that the stub declares non-null is built value by value too, so that each one is checked; P-346: so is one with a slice or map
        // value of a non-null type, made non-nil ([orEmpty])
        if (n >= 2 && (conv.any { it.isNotEmpty() } || stub.nonNull.isNotEmpty() || tupleParts(c, stub)?.any { GoNilReads.nilShaped(it) } == true)) {
            return convertedTuple(c, stub, goCall)
        }
        // P-545: the explicit type arguments of the tuple where Go would infer a named type from the results (`context.CancelFunc` for a `() -> Unit`): a
        // `*rt.Pair[context.Context, context.CancelFunc]` is no `*rt.Pair[context.Context, func()]`, the single values are assignable
        val targs = if (n >= 2) namedResultTypes(c, stub) else emptyList()
        fun tuple(name: String) = Call(Selector(rt(), name), listOf(goCall), targs = targs, pos = p)
        if (stub.asResult) {
            val token = conv.firstOrNull().orEmpty()
            // P-346 (Q799): the success value of a non-null slice or map type is never nil (`getOrNull()` would read it as null)
            val value = ((c.type as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.arguments?.singleOrNull() as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type
            val plain = when {
                value == null || !GoNilReads.nilShaped(value) -> "ResultOf"
                GoNilReads.isMap(value) -> "ResultOfMap"
                else -> "ResultOfSlice"
            }
            val helper = when {
                n == 0 -> "ResultErr"
                n == 1 -> when (token) { "" -> plain; "bytes" -> "ResultOfBytes"; "val" -> "ResultOfPtr"; else -> { host.unsupported(c, "fResult of the Go ${stub.name} with the result conversion '$token'"); return null } }
                else -> "ResultOf$n"
            }
            return tuple(helper)
        }
        // P-304: the func value that Go returns, as it is (no reader)
        val keep = raw && n == 1 && conv.firstOrNull().orEmpty().startsWith("fn:")
        if (stub.error) {
            val value = when (n) { 0 -> rtCall("Check", goCall, pos = p); 1 -> rtCall("Must", goCall, pos = p); else -> tuple("Must$n") }
            return if (n == 1) (if (keep) nonNull(value, 0, callee, stub, p) else convertResult(nonNull(value, 0, callee, stub, p), conv.firstOrNull().orEmpty(), c.type, c, stub)) else value
        }
        return when (n) {
            0 -> goCall
            1 -> if (keep) nonNull(goCall, 0, callee, stub, p) else convertResult(nonNull(goCall, 0, callee, stub, p), conv.firstOrNull().orEmpty(), c.type, c, stub)
            2 -> tuple("MakePair")
            else -> tuple("MakeTriple")
        }
    }

    /**
     * P-545: the Go types of the tuple that the call [c] gives, when one of its values is a function or a channel, whose Go result can be a named type
     * (`context.CancelFunc`); empty otherwise, where Go's inference gives the declared types.
     */
    private fun namedResultTypes(c: IrCall, stub: GoStub): List<GoType> {
        val parts = tupleParts(c, stub) ?: return emptyList()
        if (parts.none { FuncTypes.isFunctionType(it) || TypeMapper.isChan(it) }) return emptyList()
        return parts.map { host.goType(c, it) ?: return emptyList() }
    }
}

/** P-442: the head of the conversion token of a pointer to a Go integer that Kotlin holds in a wider type: `ptr:uint32`, `ptr:int32`, `ptr:uintptr`. */
internal const val PTR = "ptr:"

/** P-341: the receivers of a Go method (not a package function, a field or a synthesised member) whose read may come with `io.EOF`. */
private val EOF_LATER_RECEIVERS = setOf("value", "pointer", "interface")

/**
 * P-341 (ADR-0054): the Go methods whose documented contract hands over data together with an error, `io.EOF` included, and whose data Kotlin keeps when the
 * error is `io.EOF` (`rt.EOFLater`): the Go name, the Kotlin parameter types and the Kotlin type of the value. `Read` / `ReadAt` are io.Reader / io.ReaderAt
 * (also `os.File`, `net.Conn`, `gzip.Reader`, `bufio.Reader`, ...); `ReadString` / `ReadBytes` / `ReadSlice` are bufio.Reader's and bytes.Buffer's (the text
 * before the end of the stream). Not here: `Write` (a short write is a failure: its error explains it), `Peek`, `ReadFull` / `ReadAtLeast` / `CopyN` (a short
 * result is reported by the error), `ReadLine` / `ReadRune` / `ReadByte` (never data and an error together).
 */
internal val EOF_LATER: Map<String, Pair<List<String>, String>> = mapOf(
    "Read" to (listOf("kotlin.ByteArray") to "kotlin.Int"),
    "ReadAt" to (listOf("kotlin.ByteArray", "kotlin.Long") to "kotlin.Int"),
    "ReadString" to (listOf("kotlin.UByte") to "kotlin.String"),
    "ReadBytes" to (listOf("kotlin.UByte") to "kotlin.ByteArray"),
    "ReadSlice" to (listOf("kotlin.UByte") to "kotlin.ByteArray"),
)

/**
 * P-746: true when the Go method [name] with these Kotlin parameter types and result (class name and nullability each) is one of [EOF_LATER]. A `ByteArray`
 * is a Go slice, which a stub declares nullable unless the package makes the bind data know better (`go.io.Reader`): `ByteArray?` is the same Go method.
 * Any other nullable type stands for a Go pointer (`*int`), which no method of the list has.
 */
internal fun hasEofLaterShape(name: String, params: List<Pair<String?, Boolean>>, result: Pair<String?, Boolean>): Boolean {
    val shape = EOF_LATER[name] ?: return false
    fun matches(type: Pair<String?, Boolean>, expected: String) = type.first == expected && (!type.second || expected == "kotlin.ByteArray")
    return params.size == shape.first.size && params.indices.all { matches(params[it], shape.first[it]) } && matches(result, shape.second)
}
