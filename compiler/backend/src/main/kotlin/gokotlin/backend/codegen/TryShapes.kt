package gokotlin.backend.codegen

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.TypeMapper
import gokotlin.backend.lower.cannotComplete
import gokotlin.goast.Block
import gokotlin.goast.Break
import gokotlin.goast.Call
import gokotlin.goast.ExprStmt
import gokotlin.goast.For
import gokotlin.goast.GoType
import gokotlin.goast.ForRange
import gokotlin.goast.GoStmt
import gokotlin.goast.Goto
import gokotlin.goast.Ident
import gokotlin.goast.If
import gokotlin.goast.Labeled
import gokotlin.goast.Return
import gokotlin.goast.Select
import gokotlin.goast.Switch
import gokotlin.goast.TypeSwitch
import gokotlin.backend.lower.Effects
import gokotlin.backend.lower.inLibraryPackage
import gokotlin.backend.lower.isStableField
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrBreak
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrCatch
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrContinue
import org.jetbrains.kotlin.ir.expressions.IrDoWhileLoop
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrLoop
import org.jetbrains.kotlin.ir.expressions.IrRichFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrElseBranch
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrStringConcatenation
import org.jetbrains.kotlin.ir.expressions.IrTry
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.expressions.IrWhileLoop
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.isNullConst
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid

/**
 * P-246 (ADR-0006 amendment): which `try` needs no closure called at once. The analysis reads the IR after [gokotlin.backend.lower.ExpressionToStatementLowering]
 * (a `try` body and its catches are statement blocks, a `try` value is stored into a temporary) and decides; IrToGo writes the Go.
 *
 * - **Error check** ([errorCheck]): the body can throw only through the `error` of its Go calls (one or, P-272, several). Everything else in the body is
 *   [safe]: it cannot throw. The one catch clause catches `Throwable`, `Exception` or `GoError`, the classes a Go error can be; there is no `finally`. The Go
 *   is `x, err := f()` and `if err != nil { <catch> }` per call, the rest of the body after it.
 * - **Tail** ([tail]): a `try` that is the last statement of a function (or is followed by the `return` of its own value) needs no closure either: the
 *   `finally` and the catch handler are deferred by the function itself, the catch handler sets the function's named result.
 *
 * When in doubt the answer is no, and the `try` keeps the closure with `recover` (S4-02): a missed shape costs readability, a wrong one would change what
 * the program does.
 */
class TryShapes(
    private val isMember: (IrFunction) -> Boolean,
    private val hasAccessorMethods: (IrProperty) -> Boolean,
    /** The Go name of a local declaration (GoNaming.local). */
    private val localName: (IrDeclaration) -> String,
) {
    private val answers = gokotlin.backend.lower.CalleeAnswers()

    /** The statement of the body that holds the Go call: the call alone, the declaration `val x = f()`, the assignment `x = f()`. */
    enum class SiteKind { CALL, DECLARE, STORE }

    /** The statement [index] of the body that holds the Go call [call] (of [kind]). */
    class Site(val index: Int, val call: IrCall, val kind: SiteKind)

    /**
     * An error check: the body [statements] whose statements [sites] (in order, at least one) hold the Go calls; the only catch clause is [catch]. With
     * several sites (P-272) the catch is printed once per call ([copyable]).
     */
    class ErrorCheck(val catch: IrCatch, val catchKind: String, val statements: List<IrStatement>, val sites: List<Site>)

    /**
     * The error check that [t] is, or null. [fn] is the function whose body holds [t] (its `return`s are plain jumps there).
     */
    fun errorCheck(t: IrTry, fn: IrFunction?): ErrorCheck? {
        if (t.finallyExpression != null || t.catches.size != 1) return null
        val c = t.catches.single()
        val catchKind = TypeMapper.exceptionClass(c.catchParameter.type)?.let { TypeMapper.exceptionName(it) } ?: return null
        if (catchKind !in GO_ERROR_CATCHES) return null
        val body = t.tryResult
        if (body is IrContainerExpression && body.origin != null) return null
        val statements: List<IrStatement> = if (body is IrContainerExpression) body.statements else listOf(body)
        val sites = ArrayList<Site>()
        for ((i, s) in statements.withIndex()) {
            val found = siteOf(s, fn)
            if (found != null) { sites += Site(i, found.first, found.second); continue }
            if (!safeStatement(s, fn)) return null
        }
        if (sites.isEmpty()) return null
        // P-272: several calls print the catch once per call: only a short one that Go may see twice, whose names no declaration of the body hides
        if (sites.size > 1 && (!copyable(c.result, sites.size) || hides(statements.subList(0, sites.last().index), c))) return null
        return ErrorCheck(c, catchKind, statements, sites)
    }

    /**
     * P-272: true when the catch body [e] may be printed once for each of [calls] Go calls: its copies add at most [MAX_COPIED] statements (see [size]),
     * and it has nothing that Go would see twice beyond its own block: no class or function (a local class or lambda is a declaration of the file), no
     * loop (a Go label is one per function), no `try`. A `return`, `break` or `continue` stays a plain jump in every copy.
     */
    private fun copyable(e: IrExpression, calls: Int): Boolean {
        if ((calls - 1) * size(e) > MAX_COPIED) return false
        var ok = true
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                if (!ok) return
                when (element) {
                    is IrClass, is IrFunction, is IrFunctionExpression, is IrFunctionReference, is IrRichFunctionReference, is IrLoop, is IrTry -> ok = false
                    else -> element.acceptChildren(this, null)
                }
            }
        }, null)
        return ok
    }

    /**
     * P-272: true when a declaration of [declarations] (statements of the body before its last Go call) has the Go name of a local that the catch [c] reads,
     * writes or calls and does not declare itself: a copy of the catch after that declaration, in its Go scope, would mean the body's local (Kotlin's
     * catch does not see the body's locals).
     */
    private fun hides(declarations: List<IrStatement>, c: IrCatch): Boolean {
        val declared = declarations.filterIsInstance<IrVariable>().mapTo(HashSet()) { localName(it) }
        if (declared.isEmpty()) return false
        val own = HashSet<IrDeclaration>()
        val used = ArrayList<IrDeclaration>()
        c.result.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitVariable(declaration: IrVariable) { own += declaration; super.visitVariable(declaration) }
            override fun visitGetValue(expression: IrGetValue) { used += expression.symbol.owner }
            override fun visitSetValue(expression: IrSetValue) { used += expression.symbol.owner; super.visitSetValue(expression) }
            override fun visitCall(expression: IrCall) {
                val f = expression.symbol.owner
                if (f.parent is IrFunction) used += f // a local function
                super.visitCall(expression)
            }
        })
        return used.any { it !in own && it !== c.catchParameter && localName(it) in declared }
    }

    /** The statements of [e] as a reader counts them: a block its statements, an `if` / `when` one plus those of its branches, anything else one. */
    private fun size(e: IrStatement): Int = when (e) {
        is IrContainerExpression -> e.statements.sumOf { size(it) }
        is IrWhen -> 1 + e.branches.sumOf { size(it.result) }
        is IrTypeOperatorCall -> if (e.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) size(e.argument) else 1
        else -> 1
    }

    /** The Go call of the statement [s] when [s] is a site of an error check (see [SiteKind]). */
    private fun siteOf(s: IrStatement, fn: IrFunction?): Pair<IrCall, SiteKind>? = when {
        s is IrCall -> s.takeIf { errorCall(it, fn, valueUsed = false) }?.let { it to SiteKind.CALL }
        s is IrTypeOperatorCall && s.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT -> (s.argument as? IrCall)?.takeIf { errorCall(it, fn, valueUsed = false) }?.let { it to SiteKind.CALL }
        s is IrVariable && !s.isLateinit && s.origin != IrDeclarationOrigin.FOR_LOOP_VARIABLE && s.origin != IrDeclarationOrigin.FOR_LOOP_ITERATOR ->
            (s.initializer as? IrCall)?.takeIf { errorCall(it, fn) && hasValue(it) }?.let { it to SiteKind.DECLARE }
        s is IrSetValue && (s.symbol.owner as? IrVariable)?.isLateinit != true -> (s.value as? IrCall)?.takeIf { errorCall(it, fn) && hasValue(it) }?.let { it to SiteKind.STORE }
        else -> null
    }

    private fun hasValue(c: IrCall): Boolean = GoStub.ofFunction(c.symbol.owner)?.results == 1

    /**
     * True for the call of a Go function whose `error` is thrown (`rt.Check(f())`, `rt.Must(f())`) with at most one other result, no result that Kotlin
     * checks for nil (`rt.NonNil` throws), a result conversion that cannot fail, and arguments that are [safe] and give Go nothing to call back into Kotlin
     * with: no function value, no Kotlin object that implements a Go interface. P-291: a call whose value nobody reads ([valueUsed] false, `stat(path)` as a
     * statement) is neither checked nor converted (`_, err := os.Stat(path)`), so its result may be one Kotlin would check.
     */
    private fun errorCall(c: IrCall, fn: IrFunction?, valueUsed: Boolean = true): Boolean {
        val callee = c.symbol.owner
        val stub = GoStub.ofFunction(callee) ?: return false
        if (callee.correspondingPropertySymbol != null) return false
        if (!stub.error || stub.asResult || stub.results > 1 || stub.via.isNotEmpty()) return false
        if (stub.recv in setOf("convert", "operator", "copy", "call")) return false
        if (valueUsed && stub.results == 1 && (0 in stub.nonNull || stub.returns.firstOrNull().orEmpty() !in SAFE_RESULT_TOKENS)) return false
        var position = 0
        for ((i, param) in callee.parameters.withIndex()) {
            val a = c.arguments.getOrNull(i)
            if (param.kind == IrParameterKind.Regular) {
                val token = stub.params.getOrNull(position++).orEmpty()
                if (!safeArgumentToken(token)) return false
            }
            if (a == null) continue
            if (a is IrVararg) {
                for (el in a.elements) if (el !is IrExpression || !safeArgument(el, fn)) return false
                continue
            }
            if (!safeArgument(a, fn)) return false
        }
        return true
    }

    private fun safeArgumentToken(token: String): Boolean = token in SAFE_ARGUMENT_TOKENS || PLAIN_CONVERSION.matches(token)

    private fun safeArgument(a: IrExpression, fn: IrFunction?): Boolean = safe(a, fn) && !callsBack(a.type)

    /** True when a value of [t] could make Go call Kotlin code: a function value, a Kotlin object that implements a Go interface. */
    private fun callsBack(t: IrType): Boolean {
        if (FuncTypes.isFunctionType(t)) return true
        val c = (t as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner ?: return false
        if (c.isExternal) return false
        return implementsGo(c, HashSet())
    }

    private fun implementsGo(c: IrClass, seen: MutableSet<IrClass>): Boolean {
        if (!seen.add(c)) return false
        for (st in c.superTypes) {
            val s = (st as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner ?: continue
            if (GoStub.isStubClass(s) || (s.isExternal && GoStub.of(s) != null)) return true
            if (implementsGo(s, seen)) return true
        }
        return false
    }

    /** A statement of a body that cannot throw: see [safe]. */
    fun safeStatement(s: IrStatement, fn: IrFunction?): Boolean = when (s) {
        is IrVariable -> !s.isLateinit && (s.initializer?.let { safe(it, fn) } ?: true)
        is IrExpression -> safe(s, fn)
        else -> false
    }

    /**
     * True when [e] cannot throw: constants, reads of locals (not `lateinit`), assignments of such values, string templates of strings and numbers, the
     * operators of numbers that cannot fail (not an integer `/` or `%`), comparisons of numbers and strings, type tests and smart casts, `if` / `when` and
     * blocks of such parts, jumps, and reads of fields through `this`, a parameter or a `val` that holds a new object of the program. Any call of a function
     * (a Kotlin one or a Go one), a cast, `!!`, an index, an object, a constructor is not safe.
     */
    fun safe(e: IrExpression, fn: IrFunction?): Boolean = when (e) {
        is IrConst -> true
        is IrGetValue -> (e.symbol.owner as? IrVariable)?.isLateinit != true
        is IrSetValue -> (e.symbol.owner as? IrVariable)?.isLateinit != true && safe(e.value, fn)
        is IrGetObjectValue -> TypeMapper.isUnit(e.type)
        is IrStringConcatenation -> e.arguments.all { plainText(it.type) && safe(it, fn) }
        is IrTypeOperatorCall -> e.operator in SAFE_TYPE_OPERATORS && safe(e.argument, fn)
        is IrWhen -> e.branches.all { safe(it.condition, fn) && safe(it.result, fn) }
        is IrContainerExpression -> e.origin == null && e.statements.all { safeStatement(it, fn) }
        is IrReturn -> fn != null && e.returnTargetSymbol.owner === fn && safe(e.value, fn)
        is IrBreak, is IrContinue -> true
        is IrWhileLoop -> e.origin == null && safe(e.condition, fn) && (e.body?.let { safe(it, fn) } ?: true)
        is IrDoWhileLoop -> e.origin == null && safe(e.condition, fn) && (e.body?.let { safe(it, fn) } ?: true)
        is IrGetField -> e.receiver?.let { trusted(it) } ?: true // without a receiver: a package variable
        is IrCall -> safeCall(e, fn)
        else -> false
    }

    private fun safeCall(c: IrCall, fn: IrFunction?): Boolean {
        val callee = c.symbol.owner
        GoStub.ofFunction(callee)?.let { return goPackageValue(callee, it) }
        val args = c.arguments
        return when (val kind = Builtins.classify(callee, args.size)) {
            is CalleeKind.Operator -> args.all { it != null && safe(it, fn) } && (kind.op != "==" || callee.name.asString() != "EQEQ" || comparable(args))
            is CalleeKind.Primitive -> args.all { it != null && safe(it, fn) } && !(kind.name in INTEGER_DIVISIONS && kind.owner !in FLOATING)
            is CalleeKind.StringPlus -> args.size == 2 && args.all { it != null && safe(it, fn) } && plainText(args[1]!!.type)
            is CalleeKind.PropertyRead -> callee.parent is IrFile && !kind.property.isLateinit && !kind.property.isDelegated && kind.property.backingField != null
            is CalleeKind.ArrayOp -> kind.op == "size" && args.size == 1 && args[0]?.let { safe(it, fn) } == true
            else -> fieldRead(c)
        }
    }

    /**
     * P-291 (Q714): the read of a Go package variable or constant (`http.ErrUseLastResponse`, `fs.SkipDir`, `slog.LevelDebug`): a top-level property of a binding
     * stub whose value is not checked for nil (no `nonNull`, rt.NonNil throws) and whose conversion cannot fail (none, `error` is rt.WrapError, `bytes` rt.Int8s).
     * Any other Go declaration (a function, a method, a field) is not safe.
     */
    private fun goPackageValue(callee: IrSimpleFunction, stub: GoStub): Boolean {
        val property = callee.correspondingPropertySymbol?.owner ?: return false
        if (property.getter !== callee || property.parent !is IrFile || callee.parameters.isNotEmpty()) return false
        if (TypeMapper.isMutableList(callee.returnType)) return false
        return stub.nonNull.isEmpty() && stub.returns.size <= 1 && stub.returns.firstOrNull().orEmpty() in SAFE_RESULT_TOKENS
    }

    /** `x.name` of a property of a class of the program that is a plain Go field (no accessor method, not `lateinit`, not delegated) on a [trusted] receiver. */
    private fun fieldRead(c: IrCall): Boolean {
        val callee = c.symbol.owner
        val property = callee.correspondingPropertySymbol?.owner ?: return false
        if (property.getter !== callee || callee.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR || callee.isFakeOverride) return false
        if (property.isLateinit || property.isDelegated || !isMember(callee) || hasAccessorMethods(property)) return false
        val receiver = c.arguments.getOrNull(0) ?: return false
        return c.arguments.size == 1 && trusted(receiver)
    }

    /**
     * A receiver whose field is read without a nil check: `this`, a parameter of a named function (a `null` there would have failed at the call, as Kotlin
     * checks a parameter on entry), a `val` that holds a new object of the program. A local that holds the result of a call or a field may be a `nil` that Go
     * put into a non-null Kotlin value (`json.Unmarshal` of a JSON `null`), whose read panics: that one is not trusted.
     */
    private fun trusted(r: IrExpression): Boolean {
        var x = r
        while (x is IrTypeOperatorCall && x.operator == IrTypeOperator.IMPLICIT_CAST) x = x.argument
        if (x !is IrGetValue || x.type.isMarkedNullable()) return false
        return when (val owner = x.symbol.owner) {
            is IrValueParameter -> owner.kind == IrParameterKind.DispatchReceiver || owner.kind == IrParameterKind.ExtensionReceiver ||
                (owner.parent as? IrFunction)?.origin != IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA
            is IrVariable -> !owner.isVar && !owner.isLateinit && owner.initializer is IrConstructorCall
            else -> false
        }
    }

    /** `a == b` that compares numbers, strings, booleans or chars (or with `null`): no `equals` of a class runs. */
    private fun comparable(args: List<IrExpression?>): Boolean {
        if (args.size != 2) return false
        if (args.any { it?.isNullConst() == true }) return true
        return args.all { it != null && plainText(it.type) }
    }

    /** A value that a string template or `+` writes without calling Kotlin code: a string, a number, a boolean, a char (nullable or not). */
    private fun plainText(t: IrType): Boolean = t.classFqName?.asString().let { it == "kotlin.String" || it in Operators.OWNERS }

    // ------------------------------------------------------------ `finally` as `defer c.M()`

    /**
     * P-272: the call of the `finally` block of [t] that Go may defer as it is (`defer c.Unlock()`, no func literal), or null. Go evaluates the receiver and
     * the method value when the `defer` is registered, Kotlin when the block runs; the two agree when
     *
     * - the block is that one call of a method without arguments (no extension receiver, no type arguments, not `suspend`, not an accessor, no `super`):
     *   nothing else is evaluated early;
     * - the receiver is a `val` (not `lateinit`) or a parameter, read as it is (no smart cast) and stored nowhere in [t]: no code changes it in between;
     *   a `var` (a closure may store into it) is not; P-543: a `val` field of one (`c.mu`, [isStableField]) is, a `var` field (any code may store it) is not;
     * - the method is declared with a pointer receiver on the struct the receiver points to: a final class of the program (its own method, not an
     *   inherited one, which Go promotes through the embedded base), a Go struct of a binding stub (`recv = "pointer"`, no `via`: not promoted through an
     *   embedded field; no `error`, which the call would throw), or a stdlib class that is a pointer to a Go struct ([TypeMapper.mapFq]: `*sync.Mutex`,
     *   `*sync.WaitGroup`, `*strings.Builder`, `*rt.Scope`, all with pointer-receiver methods). The method value then holds the pointer: registering it
     *   cannot panic (a `nil` reaches the method when it runs, as the Kotlin call would), and the struct is read when the method runs. An interface (a
     *   `nil` one panics at the `defer`), an open class, a value receiver (a copy of the struct at the `defer`) are not.
     *
     * P-291 (X8): a Go method whose `error` the block drops is deferred as well, Go drops a deferred call's results: the `fResult` twin as a statement
     * (`rows.closeResult()`, `recv = "pointer"`, `asResult`, no value result) and the call alone in a `try` whose only catch is an empty `catch (_: Throwable)`
     * ([droppedError]). The receiver may then also be a Go interface when it is a local `val` that holds `x!!` (`val body = resp.body!!`) or a checked read of a
     * value that the binding declares non-null (`val body = resp.body`, `rt.NonNil`, P-463): the check made it a non-nil interface, so registering `body.Close` cannot panic.
     *
     * IrToGo checks the Go of the block as well: one statement `x.M()` (or `_ = x.M()`) with no arguments.
     */
    fun deferredCall(t: IrTry): IrCall? {
        return deferredCall(t, t.finallyExpression ?: return null)
    }

    /**
     * P-543: the call that is the whole block [lambda] of a `defer { }` when Go may defer it as it is, by the rule of the `finally` above; [body] is the function around it. So may
     * `ch.close()` (`defer close(ch)`), the call of a function value (`defer cancel()`) and of a top-level function of the program, when their operands are the same at the end of the function:
     * constants, `val`s, parameters and `val` fields of them ([Effects.of] has no bit for them).
     */
    fun deferredCall(lambda: IrFunction, body: IrElement): IrCall? {
        val only = (lambda.body as? IrBlockBody)?.statements?.singleOrNull() ?: return null
        val e = unwrapped(if (only is IrReturn && only.returnTargetSymbol == lambda.symbol) only.value else only)
        deferredCall(body, e)?.let { return it }
        val call = e as? IrCall ?: return null
        val callee = call.symbol.owner
        if (call.superQualifierSymbol != null || callee.isSuspend || callee.isInline || callee.typeParameters.any { it.isReified }) return null
        val effects = Effects(body, answers)
        if (call.arguments.any { it == null || it.type.isMarkedNullable() || effects.of(it) != 0 }) return null
        return call.takeIf {
            when (val kind = Builtins.classify(callee, call.arguments.size)) {
                CalleeKind.Invoke, CalleeKind.LocalFunction -> true
                CalleeKind.UserFunction -> callee.parent is IrPackageFragment && !inLibraryPackage(callee) && GoStub.ofFunction(callee) == null && callee.typeParameters.isEmpty()
                // a channel, or a method of a stdlib class that is a pointer: registering it cannot fail
                is CalleeKind.GoIntrinsic -> kind.spec.into == null && callee.correspondingPropertySymbol == null && call.arguments.firstOrNull()?.type?.let { TypeMapper.map(it) }.let { it is GoType.Chan || it is GoType.Pointer }
                else -> false
            }
        }
    }

    /** See above: [block] is run at the end of [t]. */
    private fun deferredCall(t: IrElement, block: IrStatement): IrCall? {
        var e: IrStatement = unwrapped(block)
        var dropsError = false
        if (e is IrTry) { e = droppedError(e) ?: return null; dropsError = true }
        val call = e as? IrCall ?: return null
        val callee = call.symbol.owner
        if (call.superQualifierSymbol != null || callee.isSuspend || callee.isInline || callee.isFakeOverride || callee.correspondingPropertySymbol != null) return null
        if (callee.typeParameters.isNotEmpty() || call.typeArguments.isNotEmpty()) return null
        if (callee.parameters.none { it.kind != IrParameterKind.Regular }) return call.takeIf { packageFunction(t, call, dropsError) }
        if (callee.parameters.size != 1 || callee.parameters[0].kind != IrParameterKind.DispatchReceiver) return null
        val r = call.arguments.singleOrNull() ?: return null
        if (r.type.isMarkedNullable()) return null
        val owner = (r as? IrGetValue)?.symbol?.owner
        val stable = when (owner) {
            is IrVariable -> !owner.isVar && !owner.isLateinit
            is IrValueParameter -> true
            else -> isStableField(r)
        }
        if (!stable || owner != null && stores(t, owner) != 0) return null
        val cls = (r.type as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner ?: return null
        if (callee.parent !== cls) return null // declared on the receiver's own type: not inherited, not promoted
        if (GoStub.isStubClass(cls) && GoStub.isInterface(cls)) return call.takeIf { dropsError && owner != null && checkedInterface(owner, callee) }
        return call.takeIf { pointerMethod(cls, callee, r.type, dropsError) }
    }

    /**
     * See [deferredCall], P-291: [call] (in the `finally` of [t]) is the call of a Go package function (`os.RemoveAll(dir)`) whose arguments Go may evaluate at
     * the `defer`: constants and [stableRead]s, passed as they are (no conversion token, no vararg), and whose `error` is dropped or which has none.
     */
    private fun packageFunction(t: IrElement, call: IrCall, dropsError: Boolean): Boolean {
        val stub = GoStub.ofFunction(call.symbol.owner) ?: return false
        if (stub.recv.isNotEmpty() || stub.pkg.isEmpty() || stub.via.isNotEmpty() || stub.nonNull.isNotEmpty() || stub.params.any { it.isNotEmpty() }) return false
        val errorDropped = if (stub.asResult) stub.error && stub.results == 0 else !stub.error || dropsError && stub.results == 0
        if (!errorDropped || (!stub.error && stub.results != 0)) return false
        return call.arguments.all { a -> a is IrConst || (a is IrGetValue && stableRead(t, a)) }
    }

    /** A read of a `val` (not `lateinit`) or a parameter, not nullable, that [t] stores nowhere: Go reads the same value at the `defer` as Kotlin at the end. */
    private fun stableRead(t: IrElement, r: IrGetValue): Boolean {
        if (r.type.isMarkedNullable()) return false
        val owner = r.symbol.owner
        val stable = when (owner) {
            is IrVariable -> !owner.isVar && !owner.isLateinit
            is IrValueParameter -> true
            else -> false
        }
        return stable && stores(t, owner) == 0
    }

    /** The statement inside the blocks of one statement and the coercions to Unit around [e]. */
    private fun unwrapped(e: IrStatement): IrStatement {
        var x = e
        while (true) {
            x = when {
                x is IrContainerExpression && x.statements.size == 1 -> x.statements.single()
                x is IrTypeOperatorCall && x.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT -> x.argument
                else -> return x
            }
        }
    }

    /**
     * P-291: the one call of the `try` [t] that drops the `error` of a Go call, `try { c.close() } catch (_: Throwable) {}`: no `finally`, one catch of `Throwable`
     * with an empty body, a body that is one call (its receiver checked by [deferredCall]). Null for any other `try`. As an error check (P-246) its Go is
     * `_ = c.Close()`: what the catch would have caught is the call's `error`, which nobody reads.
     */
    private fun droppedError(t: IrTry): IrCall? {
        if (t.finallyExpression != null || t.catches.size != 1) return null
        val c = t.catches.single()
        if (TypeMapper.exceptionClass(c.catchParameter.type)?.let { TypeMapper.exceptionName(it) } != "Throwable") return null
        val handler = c.result
        if (handler !is IrContainerExpression || handler.statements.isNotEmpty()) return null
        val call = unwrapped(t.tryResult) as? IrCall ?: return null
        val stub = GoStub.ofFunction(call.symbol.owner) ?: return null
        return call.takeIf { stub.error && !stub.asResult && stub.results == 0 }
    }

    /**
     * See [deferredCall]: [owner] is a local `val` whose initializer is `x!!`, or a call or property read of a binding whose one result is checked for nil (P-463: the
     * stub's `nonNull`; a result that is trusted without a check, P-320, is not), and [callee] a method of the Go interface (`recv = "interface"`) that returns only an
     * `error`. Not a parameter: a Go caller may pass a nil interface for a non-null one.
     */
    private fun checkedInterface(owner: IrValueDeclaration, callee: IrSimpleFunction): Boolean {
        val v = owner as? IrVariable ?: return false
        val init = v.initializer as? IrCall ?: return false
        val f = init.symbol.owner
        val notNull = f.name.asString() == "CHECK_NOT_NULL" && (f.parent as? org.jetbrains.kotlin.ir.declarations.IrPackageFragment)?.packageFqName?.asString() == "kotlin.internal.ir" ||
            // P-463: `rt.NonNil` around the read of the one result, which is not nullable
            !init.type.isMarkedNullable() && GoStub.ofFunction(f)?.let { 0 in it.nonNull && it.results <= 1 && !it.asResult } == true
        val stub = GoStub.ofFunction(callee) ?: return false
        return notNull && stub.recv == "interface" && stub.via.isEmpty() && stub.error && !stub.asResult && stub.results == 0 && stub.nonNull.isEmpty()
    }

    /**
     * See [deferredCall]: [callee], declared in [cls], is a method with a pointer receiver on the struct that a value of [type] points to. [dropsError]: the
     * call's `error` is dropped (it is no exception of the block).
     */
    private fun pointerMethod(cls: IrClass, callee: IrSimpleFunction, type: IrType, dropsError: Boolean): Boolean {
        if (GoStub.isStubClass(cls)) {
            val stub = GoStub.ofFunction(callee) ?: return false
            // the `fResult` twin of a method that returns only an `error` (`closeResult()`), or the throwing one inside a [droppedError] `try`
            val errorDropped = if (stub.asResult) stub.error && stub.results == 0 else !stub.error || dropsError && stub.results == 0
            return GoStub.isStruct(cls) && stub.recv == "pointer" && stub.via.isEmpty() && errorDropped && stub.nonNull.isEmpty()
        }
        val fq = cls.kotlinFqName.asString()
        if (TypeMapper.mapFq(fq) is GoType.Pointer) return true
        if (cls.isExternal || GoStub.ofFunction(callee) != null || TypeMapper.userClass(type) !== cls) return false
        return cls.kind == ClassKind.CLASS && cls.modality == Modality.FINAL && !cls.isValue && !cls.isInner && !TypeMapper.isErased(type)
    }

    // ------------------------------------------------------------ tail of a function

    /**
     * A `try` that ends the body of [f] (P-246), or the body of the tail `try` around it (P-248): the statements of the list from [from] on are replaced.
     *
     * - [t] is the statement at [from], or the last statement of plain blocks `{ ...; { ...; t } }` there ([blocks], outermost first: an inlined `use` or
     *   `withLock` after ReturnableBlocks, P-248); the statements of a block before its last one run first, as they did.
     * - [result] is the temporary that the `try` stores its value into when the list ends with `var r; try { ...; r = v } catch ... ; return r` (declared at
     *   [from], returned at the end, also through copies `val n = r` that only the next statement reads), whose every store in the body is the last thing the
     *   body does on its path.
     * - [inner]: the tail `try` of [t]'s body, deferred by the function after [t]'s handlers (a `try` nested at the end of a tail `try`, an inlined `use` in a
     *   tail `try`).
     * - [named]: the function's result needs a name, as a catch handler (of this `try` or of an [inner] one) sets it.
     */
    class Tail(val from: Int, val t: IrTry, val result: IrVariable?, val named: Boolean, val blocks: List<IrBlock>, val inner: Tail?)

    /** The tail `try` of [f]'s body [body], or null (see [Tail]); [hasResult]: the Go function of [f] has a result (not so for a `main` whose value is dropped, P-256). */
    fun tail(f: IrFunction, body: IrBlockBody, hasResult: Boolean = !TypeMapper.isNoResult(f.returnType)): Tail? {
        if (f is IrConstructor) return null
        if (TypeMapper.isNothing(f.returnType)) return null
        if (f is IrSimpleFunction && GoImplements.stubMethod(f)?.let { GoImplements.directMulti(f, it) } == true) return null
        return tailOf(f, body.statements, body, hasResult, null)
    }

    /**
     * The tail `try` of the statements [st] that end [f] (its body, or the body of a tail `try` whose value is stored into [outer]); [root] is [f]'s body,
     * where reads are counted. In the body of a tail `try` the store `outer = r` at the end is the `return r` of the function.
     */
    private fun tailOf(f: IrFunction, st: List<IrStatement>, root: IrElement, hasResult: Boolean, outer: IrVariable?): Tail? {
        val n = st.size
        if (n == 0) return null
        val last = st[n - 1]
        // Q692 (P-294): `return Unit` of a function without a Go result after the `try` (the expression body `fun f(p: String) = forEachLine(p) { }`) is
        // the end of the function itself: the `try` before it ends the body, the `return` is dropped with the statements it replaces
        if (outer == null && !hasResult && n >= 2 && last is IrReturn && last.returnTargetSymbol.owner === f && last.value.let { it is IrGetObjectValue && TypeMapper.isUnit(it.type) })
            return tailOf(f, st.subList(0, n - 1), root, hasResult, null)
        val from: Int
        var result: IrVariable? = null
        val x: IrStatement
        val end: IrExpression? = when {
            last is IrReturn -> if (last.returnTargetSymbol.owner === f) last.value else return null
            outer != null && last is IrSetValue && last.symbol == outer.symbol -> last.value
            else -> null
        }
        // in the body of a tail `try` whose value goes to [outer], a `try` that ends it stores that value itself: its stores are the returns
        if (end == null) { from = n - 1; x = last; result = outer }
        else {
            var v = (end as? IrGetValue)?.symbol?.owner as? IrVariable ?: return null
            if (last is IrSetValue && v.type != outer?.type) return null
            var i = n - 2
            // P-248: `val n = r; return n` (the value of an inlined `use` in a `val` that is returned): the copy is the value itself
            while (i >= 0 && st[i] === v && v.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) {
                val src = (v.initializer as? IrGetValue)?.symbol?.owner as? IrVariable ?: return null
                if (v.isVar || v.isLateinit || src.type != v.type || reads(root, v) != 1) return null
                v = src
                i--
            }
            if (i < 1) return null
            x = st[i]
            if (st[i - 1] !== v || v.initializer != null || v.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE || v.isLateinit) return null
            if (reads(root, v) != 1) return null
            from = i - 1
            result = v
        }
        val blocks = ArrayList<IrBlock>()
        var y: IrStatement = x
        while (y is IrBlock && y.origin == null && y.statements.isNotEmpty()) { blocks += y; y = y.statements.last() }
        val t = y as? IrTry ?: return null
        if (t.catches.isEmpty() && t.finallyExpression == null) return null
        if (errorCheck(t, f) != null) return null // the error check needs no defer at all
        // a `return` in the `finally` block cancels the exception in flight (Q134): that keeps the closure
        if (t.finallyExpression?.let { returnsFrom(it, f) } == true) return null
        if (listOf(t.tryResult).plus(t.catches.map { it.result }).plus(listOfNotNull(t.finallyExpression)).any { jumpsOut(it) }) return null
        // P-248: the body ends the function too, so a `try` at its end is deferred after this one's handlers
        val body = t.tryResult
        val inner = if (body is IrContainerExpression && body.origin == null) tailOf(f, body.statements, root, hasResult, result) else null
        if (result != null) {
            // the statements of the blocks before the `try` run before it: the value is stored by the `try` alone
            if (blocks.any { b -> b.statements.dropLast(1).any { stores(it, result) != 0 } }) return null
            if (t.finallyExpression?.let { stores(it, result) } ?: 0 != 0) return null
            // the stores of an inner tail `try` that stores the value itself are its own returns (checked by its own level)
            val tailStores = tailStores(t.tryResult, result, inner?.t?.takeIf { inner.result === result }) ?: return null
            if (tailStores != stores(t.tryResult, result)) return null
            if (tailStores == 0 && !cannotComplete(t.tryResult)) return null
        }
        val named = hasResult && (inner?.named == true || t.catches.any { c -> returnsFrom(c.result, f) || (result != null && stores(c.result, result) > 0) })
        return Tail(from, t, result, named, blocks, inner)
    }

    private fun reads(e: IrElement, v: IrVariable): Int {
        var n = 0
        e.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == v.symbol) n++ }
        }, null)
        return n
    }

    private fun stores(e: IrElement, v: IrValueDeclaration): Int {
        var n = 0
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitSetValue(expression: IrSetValue) { if (expression.symbol == v.symbol) n++; super.visitSetValue(expression) }
        }, null)
        return n
    }

    /**
     * The number of stores into [v] at the ends of the paths of [e] (`v = x` last in a block, in every branch of an `if` / `when` with `else`); a path may
     * end in a jump or a `throw` instead. Null when some path ends otherwise (the body would go on after the store).
     */
    private fun tailStores(e: IrExpression, v: IrVariable, innerTail: IrTry? = null): Int? = when {
        e is IrSetValue && e.symbol == v.symbol -> 1
        e === innerTail -> stores(e, v)
        e is IrWhen -> if (e.branches.isNotEmpty() && e.branches.last() is IrElseBranch) e.branches.sumOf { tailStores(it.result, v, innerTail) ?: return null } else null
        e is IrContainerExpression && e.origin == null && e.statements.isNotEmpty() -> (e.statements.last() as? IrExpression)?.let { tailStores(it, v, innerTail) }
        cannotComplete(e) -> 0
        else -> null
    }

    /** True when [e] has a `return` of [f] (not one of a lambda or local function inside). */
    private fun returnsFrom(e: IrElement, f: IrFunction): Boolean {
        var found = false
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitReturn(expression: IrReturn) { if (expression.returnTargetSymbol.owner === f) found = true; super.visitReturn(expression) }
            override fun visitClass(declaration: IrClass) {}
        }, null)
        return found
    }

    /** True when [e] has a `break` / `continue` of a loop outside of it (none can be there at the top level of a function; checked to be sure). */
    private fun jumpsOut(e: IrElement): Boolean {
        val loops = HashSet<IrElement>()
        var found = false
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitWhileLoop(loop: IrWhileLoop) { loops += loop; super.visitWhileLoop(loop) }
            override fun visitDoWhileLoop(loop: IrDoWhileLoop) { loops += loop; super.visitDoWhileLoop(loop) }
            override fun visitBreak(jump: IrBreak) { if (jump.loop !in loops) found = true }
            override fun visitContinue(jump: IrContinue) { if (jump.loop !in loops) found = true }
        }, null)
        return found
    }

    companion object {
        /** The catch classes that a Go `error` can be caught as: what `rt.Catch` sees is a `GoError` or the Kotlin exception that Go passed on. */
        val GO_ERROR_CATCHES: Set<String> = setOf("Throwable", "Exception", "GoError")

        private val SAFE_RESULT_TOKENS = setOf("", "bytes", "error")
        private val SAFE_ARGUMENT_TOKENS = setOf("", "bytes", "bytes2", "error")
        /** A Go conversion of a number (`int32(x)`), which cannot fail. */
        private val PLAIN_CONVERSION = Regex("(u?int(8|16|32|64)?|uintptr|float(32|64)|byte|rune)")
        private val SAFE_TYPE_OPERATORS = setOf(
            IrTypeOperator.IMPLICIT_CAST, IrTypeOperator.IMPLICIT_COERCION_TO_UNIT, IrTypeOperator.INSTANCEOF, IrTypeOperator.NOT_INSTANCEOF,
            IrTypeOperator.SAFE_CAST, IrTypeOperator.IMPLICIT_INTEGER_COERCION,
        )
        /** P-272: the most statements that the copies of a catch may add (`(calls - 1) * size`). */
        private const val MAX_COPIED = 4
        private val INTEGER_DIVISIONS = setOf("div", "rem", "mod", "floorDiv")
        private val FLOATING = setOf("kotlin.Float", "kotlin.Double")

        /**
         * True when Go sees [s] as a terminating statement (the Go spec, "Terminating statements"): a function with results may end there. Used where the
         * Kotlin side knows that the code cannot complete and Go has to agree.
         */
        fun terminating(s: GoStmt?): Boolean = when (s) {
            null -> false
            is Return, is Goto -> true
            is ExprStmt -> ((s.expr as? Call)?.fn as? Ident)?.name == "panic"
            is Block -> terminatingList(s.stmts)
            is If -> s.els != null && terminatingList(s.then.stmts) && terminating(s.els)
            is For -> s.cond == null && !breaks(s.body.stmts, null)
            is Labeled -> when (val inner = s.stmt) {
                is For -> inner.cond == null && !breaks(inner.body.stmts, s.label)
                is Switch, is TypeSwitch, is Select -> terminating(inner) && !breaksAny(inner, s.label)
                else -> terminating(inner)
            }
            is Switch -> s.cases.any { it.exprs == null } && s.cases.all { terminatingList(it.body) && !breaks(it.body, null) }
            is TypeSwitch -> s.cases.any { it.types == null } && s.cases.all { terminatingList(it.body) && !breaks(it.body, null) }
            is Select -> s.cases.all { terminatingList(it.body) && !breaks(it.body, null) }
            else -> false
        }

        private fun terminatingList(stmts: List<GoStmt>): Boolean = terminating(stmts.lastOrNull())

        private fun breaksAny(s: GoStmt, label: String): Boolean = when (s) {
            is Switch -> s.cases.any { breaks(it.body, label) }
            is TypeSwitch -> s.cases.any { breaks(it.body, label) }
            is Select -> s.cases.any { breaks(it.body, label) }
            else -> false
        }

        /**
         * True when [stmts] have a `break` that refers to the statement around them: an unlabelled one outside of a nested `for` / `switch` / `select`, or one
         * with [label] anywhere (function literals are functions of their own).
         */
        fun breaks(stmts: List<GoStmt>, label: String?): Boolean = stmts.any { breaks(it, label, nested = false) }

        private fun breaks(s: GoStmt, label: String?, nested: Boolean): Boolean = when (s) {
            is Break -> (s.label == null && !nested) || (label != null && s.label == label)
            is Block -> s.stmts.any { breaks(it, label, nested) }
            is If -> s.then.stmts.any { breaks(it, label, nested) } || s.els?.let { breaks(it, label, nested) } == true
            is Labeled -> breaks(s.stmt, label, nested)
            is For -> s.body.stmts.any { breaks(it, label, true) }
            is ForRange -> s.body.stmts.any { breaks(it, label, true) }
            is Switch -> s.cases.any { c -> c.body.any { breaks(it, label, true) } }
            is TypeSwitch -> s.cases.any { c -> c.body.any { breaks(it, label, true) } }
            is Select -> s.cases.any { c -> c.body.any { breaks(it, label, true) } }
            else -> false
        }
    }
}
