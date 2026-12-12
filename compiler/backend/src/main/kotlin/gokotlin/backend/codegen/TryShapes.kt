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
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrBreak
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrCatch
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrContinue
import org.jetbrains.kotlin.ir.expressions.IrDoWhileLoop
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
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/**
 * P-246 (ADR-0006 amendment): which `try` needs no closure called at once. The analysis reads the IR after [gokotlin.backend.lower.ExpressionToStatementLowering]
 * (a `try` body and its catches are statement blocks, a `try` value is stored into a temporary) and decides; IrToGo writes the Go.
 *
 * - **Error check** ([errorCheck]): the body can throw only through the `error` of one Go call. Everything else in the body is [safe]: it cannot throw. The one
 *   catch clause catches `Throwable`, `Exception` or `GoError`, the classes a Go error can be; there is no `finally`. The Go is `x, err := f()` and
 *   `if err != nil { <catch> }`, the rest of the body after it.
 * - **Tail** ([tail]): a `try` that is the last statement of a function (or is followed by the `return` of its own value) needs no closure either: the
 *   `finally` and the catch handler are deferred by the function itself, the catch handler sets the function's named result.
 *
 * When in doubt the answer is no, and the `try` keeps the closure with `recover` (S4-02): a missed shape costs readability, a wrong one would change what
 * the program does.
 */
class TryShapes(private val isMember: (IrFunction) -> Boolean, private val hasAccessorMethods: (IrProperty) -> Boolean) {

    /** The statement of the body that holds the Go call: the call alone, the declaration `val x = f()`, the assignment `x = f()`. */
    enum class SiteKind { CALL, DECLARE, STORE }

    /** An error check: the body [statements] whose statement [site] holds the Go call [call] (of [kind]); the only catch clause is [catch]. */
    class ErrorCheck(val catch: IrCatch, val catchKind: String, val statements: List<IrStatement>, val site: Int, val call: IrCall, val kind: SiteKind)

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
        var site = -1
        var call: IrCall? = null
        var kind: SiteKind? = null
        for ((i, s) in statements.withIndex()) {
            val found = siteOf(s, fn)
            if (found != null) {
                if (site >= 0) return null // one Go call per body: a second one would need the catch twice
                site = i; call = found.first; kind = found.second
                continue
            }
            if (!safeStatement(s, fn)) return null
        }
        if (site < 0) return null
        return ErrorCheck(c, catchKind, statements, site, call!!, kind!!)
    }

    /** The Go call of the statement [s] when [s] is a site of an error check (see [SiteKind]). */
    private fun siteOf(s: IrStatement, fn: IrFunction?): Pair<IrCall, SiteKind>? = when {
        s is IrCall -> s.takeIf { errorCall(it, fn) }?.let { it to SiteKind.CALL }
        s is IrTypeOperatorCall && s.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT -> (s.argument as? IrCall)?.takeIf { errorCall(it, fn) }?.let { it to SiteKind.CALL }
        s is IrVariable && !s.isLateinit && s.origin != IrDeclarationOrigin.FOR_LOOP_VARIABLE && s.origin != IrDeclarationOrigin.FOR_LOOP_ITERATOR ->
            (s.initializer as? IrCall)?.takeIf { errorCall(it, fn) && hasValue(it) }?.let { it to SiteKind.DECLARE }
        s is IrSetValue && (s.symbol.owner as? IrVariable)?.isLateinit != true -> (s.value as? IrCall)?.takeIf { errorCall(it, fn) && hasValue(it) }?.let { it to SiteKind.STORE }
        else -> null
    }

    private fun hasValue(c: IrCall): Boolean = GoStub.ofFunction(c.symbol.owner)?.results == 1

    /**
     * True for the call of a Go function whose `error` is thrown (`rt.Check(f())`, `rt.Must(f())`) with at most one other result, no result that Kotlin
     * checks for nil (`rt.NonNil` throws), a result conversion that cannot fail, and arguments that are [safe] and give Go nothing to call back into Kotlin
     * with: no function value, no Kotlin object that implements a Go interface.
     */
    private fun errorCall(c: IrCall, fn: IrFunction?): Boolean {
        val callee = c.symbol.owner
        val stub = GoStub.ofFunction(callee) ?: return false
        if (callee.correspondingPropertySymbol != null) return false
        if (!stub.error || stub.asResult || stub.results > 1 || stub.via.isNotEmpty()) return false
        if (stub.recv in setOf("convert", "operator", "copy", "call")) return false
        if (stub.results == 1 && (0 in stub.nonNull || stub.returns.firstOrNull().orEmpty() !in SAFE_RESULT_TOKENS)) return false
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
        if (GoStub.ofFunction(callee) != null) return false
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

    // ------------------------------------------------------------ tail of a function

    /**
     * A `try` that ends the body of [f]: the statement at [index] ([t]); [result] is the temporary that the `try` stores its value into when the body ends
     * with `var r; try { ...; r = v } catch ... ; return r` (declared at [index] - 1, returned at [index] + 1), whose every store in the body is the last thing
     * the body does on its path. [named]: the function's result needs a name, as the catch handler sets it.
     */
    class Tail(val index: Int, val t: IrTry, val result: IrVariable?, val named: Boolean)

    /** The tail `try` of [f]'s body [body], or null (see [Tail]); [hasResult]: the Go function of [f] has a result (not so for a `main` whose value is dropped, P-256). */
    fun tail(f: IrFunction, body: IrBlockBody, hasResult: Boolean = !TypeMapper.isNoResult(f.returnType)): Tail? {
        if (f is IrConstructor) return null
        if (TypeMapper.isNothing(f.returnType)) return null
        if (f is IrSimpleFunction && GoImplements.stubMethod(f)?.let { GoImplements.directMulti(f, it) } == true) return null
        val st = body.statements
        val n = st.size
        if (n == 0) return null
        val last = st[n - 1]
        var index: Int
        var result: IrVariable? = null
        if (last is IrTry) index = n - 1
        else {
            if (n < 3 || last !is IrReturn || last.returnTargetSymbol.owner !== f) return null
            val v = (last.value as? IrGetValue)?.symbol?.owner as? IrVariable ?: return null
            val t = st[n - 2] as? IrTry ?: return null
            if (st[n - 3] !== v || v.initializer != null || v.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE || v.isLateinit) return null
            if (reads(body, v) != 1 || t.finallyExpression?.let { stores(it, v) } ?: 0 != 0) return null
            val tailStores = tailStores(t.tryResult, v) ?: return null
            if (tailStores != stores(t.tryResult, v)) return null
            if (tailStores == 0 && !cannotComplete(t.tryResult)) return null
            index = n - 2
            result = v
        }
        val t = st[index] as IrTry
        if (t.catches.isEmpty() && t.finallyExpression == null) return null
        if (errorCheck(t, f) != null) return null // the error check needs no defer at all
        // a `return` in the `finally` block cancels the exception in flight (Q134): that keeps the closure
        if (t.finallyExpression?.let { returnsFrom(it, f) } == true) return null
        if (listOf(t.tryResult).plus(t.catches.map { it.result }).plus(listOfNotNull(t.finallyExpression)).any { jumpsOut(it) }) return null
        val named = hasResult && t.catches.any { c -> returnsFrom(c.result, f) || (result != null && stores(c.result, result) > 0) }
        return Tail(index, t, result, named)
    }

    private fun reads(e: IrElement, v: IrVariable): Int {
        var n = 0
        e.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == v.symbol) n++ }
        }, null)
        return n
    }

    private fun stores(e: IrElement, v: IrVariable): Int {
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
    private fun tailStores(e: IrExpression, v: IrVariable): Int? = when {
        e is IrSetValue && e.symbol == v.symbol -> 1
        e is IrWhen -> if (e.branches.isNotEmpty() && e.branches.last() is IrElseBranch) e.branches.sumOf { tailStores(it.result, v) ?: return null } else null
        e is IrContainerExpression && e.origin == null && e.statements.isNotEmpty() -> (e.statements.last() as? IrExpression)?.let { tailStores(it, v) }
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
        private fun breaks(stmts: List<GoStmt>, label: String?): Boolean = stmts.any { breaks(it, label, nested = false) }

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
