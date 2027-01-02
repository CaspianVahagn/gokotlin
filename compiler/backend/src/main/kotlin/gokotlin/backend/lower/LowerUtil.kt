package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktOrigins
import gokotlin.backend.codegen.GoNameRules
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.properties
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.name.Name

/** The read of a variable or parameter that runs nothing: not one of a `lateinit` local, which throws before the first assignment, also where nobody uses its value (P-666). */
internal fun isPlainRead(e: IrElement?): Boolean = e is IrGetValue && !isLateinitRead(e)

/** The read of a `lateinit` local (P-666). */
internal fun isLateinitRead(e: IrElement?): Boolean = ((e as? IrGetValue)?.symbol?.owner as? IrVariable)?.isLateinit == true

/**
 * P-181 (ADR-0049): the Go literal of `"600".toInt(8)` (a string literal and a literal radix of 2, 8, 10 or 16, only ASCII digits of the radix, no sign, a value
 * up to 2^31-1): `0o600`, `0xff`, `0b101`, `42`, zero `0`; null for any other call, which stays the run-time call. IrToGo writes it (`radixConstant`);
 * ReturnableBlocks (P-291) knows from it that such an argument is a constant.
 */
internal fun radixLiteral(c: IrCall): String? {
    val callee = c.symbol.owner
    if (callee.name.asString() != "toInt" || (callee.parent as? IrPackageFragment)?.packageFqName?.asString() != "kotlin.text" || c.arguments.size != 2) return null
    val digits = (c.arguments[0] as? IrConst)?.value as? String ?: return null
    val radix = (c.arguments[1] as? IrConst)?.takeIf { it.kind == IrConstKind.Int }?.value as? Int ?: return null
    val prefix = when (radix) { 2 -> "0b"; 8 -> "0o"; 10 -> ""; 16 -> "0x"; else -> return null }
    if (digits.isEmpty() || !digits.all { it.code < 128 && Character.digit(it, radix) >= 0 }) return null
    if (java.math.BigInteger(digits, radix).bitLength() > 31) return null
    val significant = digits.trimStart('0')
    return if (significant.isEmpty()) "0" else prefix + significant
}

/**
 * P-887: [e] is a companion object. It has no Go type of its own (its members are functions of the package), so no pass may keep it in a temporary: the companion is named again where the temporary would
 * be read, and what its first use runs stands in the place of the temporary, as a statement. `Random.Default` is a value (P-885).
 */
internal fun companionRead(e: IrExpression?): IrGetObjectValue? = when (e) {
    is IrGetObjectValue -> e.takeIf { it.symbol.owner.let { c -> c.isCompanion && c.kotlinFqName.asString() != "kotlin.random.Random.Default" } }
    is IrTypeOperatorCall -> if (e.operator == IrTypeOperator.IMPLICIT_CAST) companionRead(e.argument) else null
    else -> null
}

/**
 * P-887: the operand [e] is a companion, or `{ E; E }`, one behind its start ([EntryStarts]): what stands where a temporary of the operand would be (the start, when it has not run), and the operand that
 * names the companion behind it. Null for every other operand. [started]: what the first use runs is in front of the operand already, or nobody can tell.
 */
internal fun companionOperand(e: IrExpression?, started: Boolean = false): Pair<List<IrStatement>, IrExpression>? {
    if (e is IrBlock && e !is IrReturnableBlock && e.statements.size > 1) {
        val value = e.statements.last() as? IrExpression
        val read = companionRead(value) ?: return null
        if (!e.statements.dropLast(1).all { companionRead(it as? IrExpression) != null }) return null
        read.startedBefore = true
        return e.statements.dropLast(1) to value!!
    }
    val read = companionRead(e) ?: return null
    if (started || read.startedBefore == true) return emptyList<IrStatement>() to e!!
    val start = IrGetObjectValueImpl(read.startOffset, read.endOffset, read.type, read.symbol)
    read.startedBefore = true
    return listOf(start) to e!!
}

/** The comparison operators of the Kotlin IR intrinsics (`kotlin.internal.ir.less`, ...) that IrToGo prints as Go operators. */
internal enum class Cmp(val origin: IrStatementOrigin) { LT(IrStatementOrigin.LT), LE(IrStatementOrigin.LTEQ), GT(IrStatementOrigin.GT), GE(IrStatementOrigin.GTEQ) }

/** Small IR builders and queries shared by the S1-03 / S1-04 lowerings. Every created node copies the offsets of its origin (`//line`). */
internal class IrKit(private val ctx: GoktContext) {
    private val b = ctx.irBuiltIns

    val booleanType: IrType get() = b.booleanType

    val unitType: IrType get() = b.unitType

    /** The `kotlin.internal.ir.EQEQ` intrinsic. */
    val eqeq: IrSimpleFunctionSymbol get() = b.eqeqSymbol

    /** `l <op> r`, or null when [l] has no comparison intrinsic (not a numeric/Char type) or the operand types differ. */
    fun cmp(op: Cmp, l: IrExpression, r: IrExpression, at: IrElement): IrExpression? {
        val ltype = l.type as? IrSimpleType ?: return null
        if (ltype.classFqName != (r.type as? IrSimpleType)?.classFqName) return null
        val table = when (op) {
            Cmp.LT -> b.lessFunByOperandType
            Cmp.LE -> b.lessOrEqualFunByOperandType
            Cmp.GT -> b.greaterFunByOperandType
            Cmp.GE -> b.greaterOrEqualFunByOperandType
        }
        val fn: IrSimpleFunctionSymbol = table[ltype.classifier] ?: return unsignedCmp(op, table, l, r, at)
        val call = IrCallImpl(at.startOffset, at.endOffset, b.booleanType, fn, 0, op.origin, null)
        call.arguments[0] = l
        call.arguments[1] = r
        return call
    }

    /** `l != r` of two values of one primitive type. */
    fun notEqual(l: IrExpression, r: IrExpression, at: IrElement): IrExpression {
        val equal = IrCallImpl(at.startOffset, at.endOffset, b.booleanType, b.eqeqSymbol, 0, IrStatementOrigin.EXCLEQ, null)
        equal.arguments[0] = l
        equal.arguments[1] = r
        val not = IrCallImpl(at.startOffset, at.endOffset, b.booleanType, b.booleanNotSymbol, 0, IrStatementOrigin.EXCLEQ, null)
        not.arguments[0] = equal
        return not
    }

    /** P-07: the builtin comparison table has no unsigned types; `l < r` of two unsigned values is `less(l.compareTo(r), 0)`, the shape fir2ir gives it. */
    private fun unsignedCmp(op: Cmp, table: Map<org.jetbrains.kotlin.ir.symbols.IrClassifierSymbol, IrSimpleFunctionSymbol>, l: IrExpression, r: IrExpression, at: IrElement): IrExpression? {
        val cls = (l.type as? IrSimpleType)?.classifier?.owner as? org.jetbrains.kotlin.ir.declarations.IrClass ?: return null
        if (cls.kotlinFqName.asString() !in UNSIGNED_TYPES) return null
        val compareTo = cls.declarations.filterIsInstance<org.jetbrains.kotlin.ir.declarations.IrSimpleFunction>()
            .firstOrNull { it.name.asString() == "compareTo" && it.parameters.size == 2 && (it.parameters[1].type as? IrSimpleType)?.classifier == cls.symbol } ?: return null
        val fn = table[b.intType.classifierOrNull ?: return null] ?: return null
        val compare = IrCallImpl(at.startOffset, at.endOffset, b.intType, compareTo.symbol, 0, null, null)
        compare.arguments[0] = l
        compare.arguments[1] = r
        val call = IrCallImpl(at.startOffset, at.endOffset, b.booleanType, fn, 0, op.origin, null)
        call.arguments[0] = compare
        call.arguments[1] = irConst(at.startOffset, at.endOffset, b.intType, IrConstKind.Int, 0)
        return call
    }

    /** `a && b` / `a || b` in the exact shape fir2ir uses (IrToGo and the expression lowering recognise it). */
    fun and(a: IrExpression, c: IrExpression, at: IrElement): IrExpression = logical(IrStatementOrigin.ANDAND, a, c, at)
    fun or(a: IrExpression, c: IrExpression, at: IrElement): IrExpression = logical(IrStatementOrigin.OROR, a, c, at)

    private fun logical(origin: IrStatementOrigin, a: IrExpression, c: IrExpression, at: IrElement): IrExpression {
        val w = IrWhenImpl(at.startOffset, at.endOffset, b.booleanType, origin)
        val andand = origin == IrStatementOrigin.ANDAND
        if (andand) {
            w.branches += IrBranchImpl(at.startOffset, at.endOffset, a, c)
            w.branches += IrBranchImpl(at.startOffset, at.endOffset, bool(true, at), bool(false, at))
        } else {
            w.branches += IrBranchImpl(at.startOffset, at.endOffset, a, bool(true, at))
            w.branches += IrBranchImpl(at.startOffset, at.endOffset, bool(true, at), c)
        }
        return w
    }

    fun bool(v: Boolean, at: IrElement): IrExpression = irConst(at.startOffset, at.endOffset, b.booleanType, IrConstKind.Boolean, v)

    fun read(v: IrVariable, at: IrElement): IrExpression = IrGetValueImpl(at.startOffset, at.endOffset, v.type, v.symbol, null)

    /** `val _t = e` (renumbered by the expression lowering). */
    fun temp(parent: org.jetbrains.kotlin.ir.declarations.IrDeclarationParent, e: IrExpression): IrVariable {
        val v = buildVariable(parent, e.startOffset, e.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("_t"), e.type, isVar = false)
        v.initializer = e
        return v
    }

    /** Evaluates [e] in a statement of [out] and gives the read of the temporary; a companion is named again behind its start ([companionOperand]). */
    fun moved(parent: org.jetbrains.kotlin.ir.declarations.IrDeclarationParent, e: IrExpression, out: MutableList<IrStatement>): IrExpression {
        companionOperand(e)?.let { (start, named) -> out += start; return named }
        return temp(parent, e).let { out += it; read(it, e) }
    }

    /** A function that stands for the one that the initializer [init] of [name] becomes later (ExpressionToStatementLowering): the owner of its temporaries. */
    fun standIn(name: Name, init: IrBody, file: IrFile): IrSimpleFunction = ctx.irBuiltIns.irFactory.buildFun {
        this.name = Name.identifier("<init-$name>")
        returnType = (init as? IrExpressionBody)?.expression?.type ?: b.unitType
        startOffset = init.startOffset
        endOffset = init.endOffset
    }.also { it.parent = file }

    /** `if (x == null) null else value`, of the type [type]. */
    fun orNull(x: IrExpression, value: IrExpression, type: IrType): IrExpression {
        val isNull = IrCallImpl(x.startOffset, x.endOffset, b.booleanType, b.eqeqSymbol, 0, IrStatementOrigin.EQEQ, null)
        isNull.arguments[0] = x
        isNull.arguments[1] = IrConstImpl.constNull(x.startOffset, x.endOffset, b.nothingNType)
        return IrWhenImpl(x.startOffset, x.endOffset, type, IrStatementOrigin.IF).also { w ->
            w.branches += IrBranchImpl(x.startOffset, x.endOffset, isNull, IrConstImpl.constNull(x.startOffset, x.endOffset, b.nothingNType))
            w.branches += IrElseBranchImpl(x.startOffset, x.endOffset, bool(true, x), value)
        }
    }

    /** Constants, and reads of a value that never changes (`val`, parameter, compiler temporary): evaluating them again gives the same result. */
    fun isStable(e: IrExpression): Boolean = when (e) {
        is IrConst, is IrGetEnumValue -> true
        is IrGetValue -> {
            val v = e.symbol.owner
            (v !is IrVariable || !v.isVar || v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) && !v.isAddressed
        }
        is IrCall -> isConstRead(e) || isOperator(e) && e.arguments.all { it != null && isStable(it) }
        else -> false
    }

    /** No side effect and no dependence on evaluation order relative to other pure expressions: constants, reads, primitive operators on those. */
    fun isPure(e: IrExpression): Boolean = when (e) {
        is IrConst, is IrGetValue, is IrGetEnumValue, is IrGetObjectValue -> true // an object is read, not run (S3-07: `Nil ->` in a when)
        is IrCall -> isConstRead(e) || isOperator(e) && e.arguments.all { it != null && isPure(it) }
        is IrTypeOperatorCall -> isPure(e.argument)
        is IrWhen -> (e.origin == IrStatementOrigin.ANDAND || e.origin == IrStatementOrigin.OROR) && e.branches.all { isPure(it.condition) && isPure(it.result) }
        else -> false
    }

    private fun isOperator(c: IrCall): Boolean {
        val kind = Builtins.classify(c.symbol.owner, c.arguments.size)
        return kind is CalleeKind.Operator || kind is CalleeKind.Primitive
    }
}

/** The read of a `const val` by its name (P-125): a Go constant, or for a NaN, an Infinity or -0.0 a variable that nothing writes. */
internal fun isConstRead(e: IrExpression): Boolean = e is IrCall && e.symbol.owner.correspondingPropertySymbol?.owner?.let { it.isConst && it.getter === e.symbol.owner } == true

/** A range expression in the shape `a..b`, `a until b` or `a..<b` (also `IntRange(a, b)`). [last] is exclusive for `until` / `..<`. */
internal class SimpleRange(val first: IrExpression, val last: IrExpression, val exclusive: Boolean)

internal fun simpleRange(e: IrExpression): SimpleRange? {
    val call = e as? IrCall ?: return null
    val fn = call.symbol.owner
    val name = fn.name.asString()
    val args = call.arguments
    if (args.size != 2) return null
    val a = args[0] ?: return null
    val b = args[1] ?: return null
    val parent = fn.parent
    return when {
        parent is org.jetbrains.kotlin.ir.declarations.IrClass && parent.kotlinFqName.asString() in COUNTABLE && (name == "rangeTo" || name == "rangeUntil") ->
            SimpleRange(a, b, exclusive = name == "rangeUntil")
        parent is IrPackageFragment && parent.packageFqName.asString() == "kotlin.ranges" && name == "until" -> SimpleRange(a, b, exclusive = true)
        // P-497: `IntRange(a, b)`, a function of the stdlib here (the class is never instantiated)
        parent is IrPackageFragment && parent.packageFqName.asString() == "kotlin.ranges" && name in RANGE_MAKERS -> SimpleRange(a, b, exclusive = false)
        else -> null
    }
}

/** `xs.indices` of a collection or an array: `0 until xs.size`; of a String `0 until length` (the byte count, D7; P-437). Null for any other expression. */
internal fun indicesRange(e: IrExpression): SimpleRange? {
    val call = e as? IrCall ?: return null
    val f = call.symbol.owner
    if (f.name.asString() != "<get-indices>" || call.arguments.size != 1) return null
    val recv = call.arguments[0] ?: return null
    val cls = recv.type.classOrNull?.owner ?: return null
    val countName = if (recv.type.fq() == "kotlin.String") "length" else "size"
    val size = cls.properties.firstOrNull { it.name.asString() == countName }?.getter ?: return null
    val last = IrCallImpl(call.startOffset, call.endOffset, size.returnType, size.symbol, 0, IrStatementOrigin.GET_PROPERTY, null)
    last.arguments[0] = recv
    val zero = irConst(call.startOffset, call.endOffset, size.returnType, IrConstKind.Int, 0)
    return SimpleRange(zero, last, exclusive = true)
}

/** P-822: a range whose two bounds a function of the stdlib takes from the call: `s.substring(1..2)`, `s.substring(t.indices)`. */
internal fun boundsAtCall(e: IrExpression): SimpleRange? = simpleRange(e) ?: indicesRange(e)

private val RANGE_MAKERS = setOf("IntRange", "LongRange", "CharRange")

/** Element types of the ranges the backend knows (D1: `Int` and `Long` are Go `int` / `int64`). */
internal val COUNTABLE: Set<String> = linkedSetOf("kotlin.Int", "kotlin.Long", "kotlin.Char", "kotlin.UInt", "kotlin.ULong")

/** P-07: the unsigned integers, whose comparison is not in the builtin tables and whose constants are the signed constants of the same width. */
internal val UNSIGNED_TYPES: Set<String> = linkedSetOf("kotlin.UByte", "kotlin.UShort", "kotlin.UInt", "kotlin.ULong")

/** True when [e] is a call of the top-level function [name] of package `kotlin.ranges`. */
internal fun isRangesFunction(e: IrExpression, name: String): Boolean {
    val c = e as? IrCall ?: return false
    val fn = c.symbol.owner
    val p = fn.parent
    return p is IrPackageFragment && p.packageFqName.asString() == "kotlin.ranges" && fn.name.asString() == name
}

internal fun IrType.fq(): String? = (this as? IrSimpleType)?.classFqName?.asString()

/**
 * True when [e] never completes normally (S4-11): its type is `Nothing`, it is a `throw`, a block whose last statement is one, or a `try`
 * whose body and every catch never complete (the try is typed `Unit` when it is a statement, though nothing follows it). A jump
 * (`return`, `break`) is `Nothing`-typed too. Go sees the same: a statement after it is unreachable, and a loop that ends with it needs no `break`.
 * P-234: a `while (true)` / `do { } while (true)` that no `break` leaves only ends by a jump out of it or an exception (Go's bare `for {}` without a
 * `break` is a terminating statement too), so a `try` whose body is such a loop cannot complete either.
 * P-256 (Q605): a `select { }` whose every case cannot complete ([selectCannotComplete]) is the same.
 */
internal fun cannotComplete(e: IrExpression): Boolean = when {
    e.type.isNothing() || e is IrThrow -> true
    // P-848: nor does one whose `finally` always jumps or throws (`try { a() } finally { return 7 }`)
    e is IrTry -> e.finallyExpression?.let(::cannotComplete) == true || cannotComplete(e.tryResult) && e.catches.all { cannotComplete(it.result) }
    // P-496: also one that ends in the middle: `{ val it = r.value; 1 }` of an inlined lambda whose argument is `Nothing`
    e is IrContainerExpression -> if (e is IrReturnableBlock) (e.statements.lastOrNull() as? IrExpression)?.let(::cannotComplete) == true else e.statements.any { (if (it is IrVariable) it.initializer else it as? IrExpression)?.let(::cannotComplete) == true }
    e is IrLoop -> e is IrWhileLoop && cannotComplete(e.condition) || (if (e is IrDoWhileLoop) endsInTrue(e.condition) else (e.condition as? IrConst)?.value == true) && !breaksOut(e)
    e is IrCall && SelectCalls.isSelect(e) -> selectCannotComplete(e)
    // an `if` / `when` with `else` whose every branch ends (`if (done) break else continue`, typed `Unit` as a statement)
    // P-842: a branch behind the `else`, or behind a condition that is `true`, does not run
    e is IrWhen && e.branches.indexOfFirst { it is IrElseBranch || endsInTrue(it.condition) }.let { last -> last >= 0 && e.branches.subList(0, last + 1).all { cannotComplete(it.result) } } -> true
    else -> divergingOperand(e) != null
}

/**
 * P-842: the condition [c] does something and is then the literal `true` (`if (run { a = 3; true }) return`). [ExpressionToStatementLowering] makes statements and the condition `true`
 * of it, after which nothing completes, so the answer has to be the same before: else the operand of a call is found out to have no value when the call is already being written.
 */
private fun endsInTrue(c: IrExpression): Boolean = when (c) {
    is IrConst -> c.value == true
    is IrReturnableBlock -> false
    is IrContainerExpression -> (c.statements.lastOrNull() as? IrExpression)?.let(::endsInTrue) == true
    else -> false
}

/**
 * P-496: the operand of [e] that never completes ([cannotComplete]), with the operands that Kotlin evaluates before it: `two(say("a"), error("x"))` runs `say("a")` and throws, the
 * call of `two` never happens (Go has no value for the operand). Null when every operand
 * of [orderedOperands] completes.
 */
internal fun divergingOperand(e: IrExpression): Pair<List<IrExpression>, IrExpression>? {
    val operands = orderedOperands(e)
    val at = operands.indexOfFirst(::cannotComplete)
    return if (at < 0) null else operands.subList(0, at) to operands[at]
}

/** The operands that [e] always evaluates, in order (of a branching expression or a loop: its first condition); empty where that is not the plain order. */
internal fun orderedOperands(e: IrExpression): List<IrExpression> = when (e) {
    is IrEnumConstructorCall -> emptyList()
    is IrFunctionAccessExpression -> e.arguments.filterNotNull().flatMap { a -> if (a is IrVararg) orderedOperands(a) else listOf(a) }
    is IrVararg -> e.elements.map { if (it is IrSpreadElement) it.expression else it as IrExpression }
    is IrStringConcatenation -> e.arguments
    is IrTypeOperatorCall -> listOf(e.argument)
    is IrSetValue -> listOf(e.value)
    is IrSetField -> listOf(e.value)
    is IrThrow -> listOf(e.value)
    is IrWhen -> e.branches.take(1).map { it.condition }
    is IrWhileLoop -> listOf(e.condition)
    else -> emptyList()
}

/**
 * P-256 (Q605): true when no case of the `select { }` [c] completes, so the code after it never runs: each case block ends in something that cannot complete
 * (`return` from the function, `throw`, `break` / `continue` of a loop around the `select`, a call of a `Nothing` function) and has no `return@onReceive`, which
 * ends the case and goes on after the `select`. Kotlin types the `select` `Unit` and asks for a statement after it (`return null`), which Go's vet reports as
 * unreachable: the Go `select` of such cases is a terminating statement. A `select` without cases waits for ever, in Go too. A block that is not the plain
 * form IrToGo reads (a lambda literal of case calls) is taken as completing.
 */
private fun selectCannotComplete(c: IrCall): Boolean {
    val block = (c.arguments.singleOrNull() as? IrFunctionExpression)?.function ?: return false
    val scope = block.parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }?.symbol
    val statements = (block.body as? IrBlockBody)?.statements ?: return false
    for (s in statements) {
        // the temporaries of the cases' arguments and their statements (P-99, P-232): evaluated before the Go `select`
        if (s is IrVariable || (s is IrBlock && s.origin == GoktOrigins.SELECT_ARGS)) continue
        val case = (SelectCalls.caseCall(s, scope)?.arguments?.lastOrNull() as? IrFunctionExpression)?.function ?: return false
        val last = (case.body as? IrBlockBody)?.statements?.lastOrNull() as? IrExpression ?: return false
        if (!cannotComplete(last) || returnsTo(case)) return false
    }
    return true
}

/** True when [f]'s body has a `return` of [f] itself (`return@onReceive`), also one inlined into it. */
private fun returnsTo(f: IrFunction): Boolean {
    var found = false
    f.body?.accept(object : IrVisitorVoid() {
        override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
        override fun visitReturn(expression: IrReturn) { if (expression.returnTargetSymbol == f.symbol) found = true else super.visitReturn(expression) }
    }, null)
    return found
}

/** True when a `break` of [loop] is in its body (a `break` cannot leave a lambda or a local function, so they need no special case). */
private fun breaksOut(loop: IrLoop): Boolean {
    var found = false
    loop.body?.accept(object : IrVisitorVoid() {
        override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
        override fun visitBreak(jump: IrBreak) { if (jump.loop === loop) found = true }
    }, null)
    return found
}

/**
 * P-337 (MK-29): the property that [e] reads when it is the read of a top-level `val` of the program that never changes once the program runs: the default getter
 * of a final `val` with a backing field (the Go package variable, set when the package is initialised, before any function runs), declared in [pkg] (its Go name is
 * not qualified by a package that a local could hide). Not a `var`, a `lateinit`, a delegated property, a custom getter (which may compute a new value each time),
 * an `expect` / `external` one or a Go binding's (a Go package variable that Go code may change). Null for anything else. Such a read is a value like a local
 * `val`: it may be read where an inlined body uses it, and no statement between can change it.
 */
internal fun stableTopLevelVal(e: IrExpression, pkg: org.jetbrains.kotlin.name.FqName?): org.jetbrains.kotlin.ir.declarations.IrProperty? {
    val c = e as? IrCall ?: return null
    val getter = c.symbol.owner
    val property = getter.correspondingPropertySymbol?.owner ?: return null
    val file = property.parent as? org.jetbrains.kotlin.ir.declarations.IrFile ?: return null
    if (property.getter !== getter || getter.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR || c.arguments.isNotEmpty() || getter.parameters.isNotEmpty()) return null
    if (property.isVar || property.isLateinit || property.isDelegated || property.isExpect || property.isExternal || property.backingField == null) return null
    if (pkg != null && file.packageFqName != pkg) return null
    if (gokotlin.backend.codegen.GoStub.ofFunction(getter) != null || UserCode.isLibrary(file) || !UserCode.isUser(file)) return null
    return property
}

/**
 * P-274: [getter] reads a field or variable that Go holds as such, not through a method, so the read runs no code: the default getter of a member property with
 * a backing field and no accessor methods (Go's `p.field`; a property of an open class or an interface is `p.X()`), or the property of a Go binding stub (a struct
 * field `r.Method`, a package variable). An inherited property is the declaration it comes from.
 */
internal fun isFieldRead(getter: IrSimpleFunction): Boolean {
    val f = if (getter.isFakeOverride) getter.resolveFakeOverride() ?: return false else getter
    val property = f.correspondingPropertySymbol?.owner ?: return false
    if (property.getter !== f) return false
    if (GoStub.ofFunction(f) != null) return true
    return f.parent is IrClass && f.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && property.backingField != null && !property.isDelegated &&
        !GoNameRules.hasAccessorMethods(property)
}

/** The supertype of [t] that is an instance of [target], with the type arguments of [t] substituted along the way (as `Generics.supertypeOf`). */
internal fun supertypeOf(t: IrType, target: IrClass): IrType? {
    val st = t as? IrSimpleType ?: return null
    (st.classifier.owner as? IrTypeParameter)?.let { tp -> for (b in tp.superTypes) supertypeOf(b, target)?.let { return it }; return null }
    val c = st.classOrNull?.takeIf { it.isBound }?.owner ?: return null
    if (c === target) return t
    val args = st.arguments.map { (it as? IrTypeProjection)?.type }
    val map = HashMap<IrTypeParameterSymbol, IrType>() // lookups only
    for ((k, p) in c.typeParameters.withIndex()) map[p.symbol] = args.getOrNull(k) ?: return null
    for (s in c.superTypes) supertypeOf(s.substitute(map), target)?.let { return it }
    return null
}
