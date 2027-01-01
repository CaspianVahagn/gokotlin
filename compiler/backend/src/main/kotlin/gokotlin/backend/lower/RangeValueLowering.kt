package gokotlin.backend.lower

import gokotlin.backend.TypeMapper
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.types.IrTypeSystemContextImpl
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstKind
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrStringConcatenation
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrStringConcatenationImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.isAny
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.isSubtypeOf
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.Name

/**
 * P-440: `first`, `last`, `step`, `isEmpty()` and `count()` of a range, which is never a Go value (S1-04), are computed from its bounds, and `for (i in r)` walks
 * the bounds directly. Two forms:
 *
 * - **A local `val`** initialised with a range expression of `Int`, `Long` or `Char` (`a..b`, `a until b`, `a..<b`, `a downTo b`, `... step <constant>`,
 *   `reversed()`, `xs.indices` / `s.indices`; the shapes of [RangeShapes]) whose every read is one of `r.first`, `r.last`, `r.step`, `r.isEmpty()`, `r.count()`,
 *   `for (i in r)`, or (P-497) `x in r`, `r == other`, `r.toString()`, `"$r"`, `println(r)`, `r step 2`, `r.reversed()` and the receiver or argument of an `inline` function (`r.map { }`), whose
 *   body has the range in the place of the parameter (also in a lambda or local function: only the bounds are captured, never a range). The `val` is replaced by the evaluation of its bounds
 *   at its own place, in Kotlin's order: a bound that is a constant, a read of a `val` / parameter, `+ - *` of those, or the `size` of an array / `length` of a
 *   string that is such a read stays an expression and is repeated where it is used; any other bound (a call, a read of a `var`, a list's `size`) goes to a
 *   temporary `_t<n>`. Each read is then the bound arithmetic (`val r = 0 until n; r.last` is `n - 1`), and the range of `for (i in r)` is the range
 *   expression rebuilt from the same bounds (`for (i in 0 until _t1)`), which [ForLoopsLowering] makes the counting loop. A temporary that no read needs (a
 *   bound only evaluated for its effect: `val r = 0 until f(); r.first`) is the bare statement, or nothing when it has no effect ([RangeBoundTemps]).
 * - **A range written at the call** (`(1..9 step 3).last`, `s.indices.last`, `(5 until 5).isEmpty()`): the same, as a value block (temporaries, then the
 *   result) that the expression lowering hoists. P-497: also its text and its equality; and it runs a second time after the stdlib's functions are inlined, whose bodies read the range
 *   they were given (`(a..b).last()` is `if (isEmpty()) throw ...; last`).
 *
 * Values, as Kotlin's `IntProgression` computes them: `first` is the first bound; `last` is the second bound (minus 1 for `until`) and, with a step,
 * `getProgressionLastElement` (a constant folded here, else `rt.ProgressionLast(first, last, step)`); `step` is the constant (negative for `downTo`);
 * `isEmpty()` is `first > last` (`first >= end` for `until`, `first < last` for `downTo`); `count()` is a constant or `rt.RangeLen(first, last, step)`.
 * `a until <the minimum of the type>` is Kotlin's empty range `1..0`: decided here for a constant bound, by `rt.UntilFirst(a, b)` / `rt.UntilLast(b)` for a bound that may hold it
 * at run time ([RangeShapes.mayBeLeast], P-649), and never needed for `xs.size` and the like.
 *
 * A `val` read any other way (passed to a function that is not inline, returned, assigned) is not rewritten at all: its `first` / `last` / ... are reported at the read that is
 * not supported, the other reads keep the diagnostics they had. A range that is a parameter, a property, a `var` or the result of a call is reported where
 * `first` / `last` / `step` / `isEmpty()` / `count()` reads it. Runs first before the inliners, so that `count()` is still the call the user wrote and the reads of a
 * `val` in an inline function's body are rewritten once, in the function itself.
 */
class RangeValueLowering(private val inlined: Boolean = false) : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val lib = RangeLib.find(module)
        for (file in module.files) {
            if (!UserCode.isUser(file)) continue
            val scan = Scan(RangeShapes(ctx, "") { _, _ -> }).also { file.acceptVoid(it) }
            if (!scan.relevant) continue
            val rewriter = Rewriter(file, ctx, lib, scan, inlined)
            if (!inlined) rewriter.reportWidened()
            file.transformChildrenVoid(rewriter)
        }
    }

    private enum class Use(val text: String) { FIRST("first"), LAST("last"), STEP("step"), IS_EMPTY("isEmpty()"), COUNT("count()"), FOR("for"), TEXT("toString()") }

    /**
     * The element type of a range value, with the minimum Kotlin's `until` compares against (`a until MIN` is the empty range `1..0`). `Int` is 64 bit (D1):
     * its `MIN_VALUE` is `Long`'s.
     */
    private enum class Elem(val fq: String, val min: Long) { INT("kotlin.Int", Long.MIN_VALUE), LONG("kotlin.Long", Long.MIN_VALUE), CHAR("kotlin.Char", 0L) }

    /** A local `val` of a range: [template] is its range expression over the bounds as they are after the `val`. */
    private class RangeValue(val template: IrExpression)

    /** A local `val` initialised with a range expression; [badUse] is its first read that is not one of the supported forms. */
    private class Candidate(
        val variable: IrVariable,
        /** The `val` the user wrote, for a temporary or an alias of it. */
        val name: String,
        /** The temporary of `?.`. */
        val safeCall: Boolean,
        /** P-780: the type of the `val` the user wrote. */
        val declared: IrType,
    ) {
        /** P-780: declared nullable or as a type [RangeCastLowering] does not replace by the class of the range. */
        val widened: Boolean get() = declared.isMarkedNullable() || declared.fq()?.startsWith("kotlin.ranges.") != true
        var badUse: IrElement? = null
        /** Its diagnostic is out (at [badUse], or the shape of its range): the other reads add none. */
        var reported = false
    }

    /** The stdlib intrinsics of the computed values, by the element type of their first parameter (`kotlin.Int`, `kotlin.Long`, `kotlin.Char`). */
    private class RangeLib(private val functions: Map<Pair<String, String>, IrSimpleFunctionSymbol>) {
        operator fun get(name: String, element: String): IrSimpleFunctionSymbol? = functions[name to element]

        companion object {
            fun find(module: IrModuleFragment): RangeLib {
                val functions = HashMap<Pair<String, String>, IrSimpleFunctionSymbol>() // lookups only
                for (f in module.files) {
                    if (f.packageFqName.asString() != "kotlin.ranges") continue
                    for (d in f.declarations) {
                        if (d !is IrSimpleFunction || d.name.asString() !in RANGE_HELPERS) continue
                        functions.putIfAbsent(d.name.asString() to (d.parameters[0].type.fq() ?: continue), d.symbol)
                    }
                }
                return RangeLib(functions)
            }
        }
    }

    private companion object {
        val RANGE_HELPERS = setOf("rangeLen", "progressionLast", "untilFirst", "untilLast", "untilLen")

        val RANGE_CLASSES = setOf(
            "kotlin.ranges.IntRange", "kotlin.ranges.IntProgression", "kotlin.ranges.LongRange", "kotlin.ranges.LongProgression",
            "kotlin.ranges.CharRange", "kotlin.ranges.CharProgression", "kotlin.ranges.UIntRange", "kotlin.ranges.UIntProgression",
            "kotlin.ranges.ULongRange", "kotlin.ranges.ULongProgression",
        )
        val FIXED_SIZE = setOf(
            "kotlin.Array", "kotlin.BooleanArray", "kotlin.CharArray", "kotlin.ByteArray", "kotlin.ShortArray", "kotlin.IntArray", "kotlin.LongArray",
            "kotlin.FloatArray", "kotlin.DoubleArray",
        )
        val ARITHMETIC = setOf("plus", "minus", "times", "unaryMinus", "unaryPlus")

        const val SUPPORTED = "a range written at the call, `(1..9 step 3).last`, or a local `val r = a..b` (`until`, `downTo`, `step`, `reversed()`, `indices`) " +
            "of Int, Long or Char that is not passed on: `r.first`, `r.last`, `r.step`, `r.isEmpty()`, `x in r`, `for (i in r)`, the collection functions such as `r.map { }`"

        /** Which read of a range [call] is, or null. Its receiver is `arguments[0]`. */
        fun useOf(call: IrCall): Use? {
            if (call.arguments.size != 1) return null
            if (call.arguments[0]?.type?.fq() !in RANGE_CLASSES) return null
            val f = call.symbol.owner
            val member = (f.parent as? IrClass)?.kotlinFqName?.asString() in RANGE_CLASSES
            return when (f.name.asString()) {
                "<get-first>" -> Use.FIRST.takeIf { member }
                "<get-last>" -> Use.LAST.takeIf { member }
                "<get-step>" -> Use.STEP.takeIf { member }
                "isEmpty" -> Use.IS_EMPTY.takeIf { member }
                "iterator" -> Use.FOR.takeIf { call.origin == IrStatementOrigin.FOR_LOOP_ITERATOR } // also `Iterable.iterator()` (P-780)
                "toString" -> Use.TEXT.takeIf { f.parent is IrClass }
                "count" -> Use.COUNT.takeIf { (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.collections" }
                else -> null
            }
        }

        /**
         * P-497: true when [call] may have a range as its receiver or an argument: an inline function, `x in r`, `==` / `equals`, `print` / `println`, the functions that make a
         * range of one, and (P-780) `withIndex()`, which [ForLoopsLowering] reads apart.
         */
        fun takesRange(call: IrCall): Boolean {
            val f = call.symbol.owner
            val pkg = (f.parent as? IrPackageFragment)?.packageFqName?.asString()
            return f.isInline || isEquality(call) || isPrint(call) || isConcat(call) || IterableSources.indexed(call) != null || f.name.asString() == "contains" && (f.parent as? IrClass)?.kotlinFqName?.asString() in RANGE_CLASSES ||
                pkg == "kotlin.ranges" && f.name.asString().let { it == "step" || it == "reversed" }
        }

        /** `a == b` (also the one inside `a != b`) and `a.equals(b)` of two ranges. */
        fun isEquality(call: IrCall): Boolean =
            (call.symbol.owner.name.asString() == "EQEQ" || call.symbol.owner.name.asString() == "equals") && call.arguments.size == 2 && call.arguments.all { it?.type?.fq() in RANGE_CLASSES }

        /** `"..." + r`. */
        fun isConcat(call: IrCall): Boolean =
            call.symbol.owner.name.asString() == "plus" && call.arguments.size == 2 && (call.symbol.owner.parent as? IrClass)?.kotlinFqName?.asString() == "kotlin.String"

        fun isPrint(call: IrCall): Boolean {
            val f = call.symbol.owner
            return call.arguments.size == 1 && f.name.asString().let { it == "println" || it == "print" } && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.io"
        }
    }

    /** Finds the candidate `val`s of a file and checks their reads. */
    private class Scan(private val shapes: RangeShapes) : IrVisitorVoid() {
        val candidates = HashMap<IrValueSymbol, Candidate>() // lookups only
        private val safeReceivers = HashSet<IrStatement>()      // lookups only (identity): the temporaries of `?.`
        private val supported = HashSet<IrGetValue>()          // lookups only (identity)
        /** False when the file has neither a range `val` nor a read of a range: nothing to do. */
        val relevant: Boolean get() = reads || candidates.isNotEmpty()
        private var reads = false

        override fun visitElement(element: IrElement) = element.acceptChildren(this, null)

        override fun visitVariable(declaration: IrVariable) {
            val init = declaration.initializer
            if (!declaration.isVar && init != null && isRange(init)) {
                val alias = (init as? IrGetValue)?.let { candidates[it.symbol] }
                candidates[declaration.symbol] = Candidate(
                    declaration,
                    name = alias?.name ?: declaration.name.asString(),
                    safeCall = declaration in safeReceivers,
                    declared = alias?.takeIf { it.widened }?.declared ?: declaration.type,
                )
                if (init is IrGetValue) supported += init
            }
            super.visitVariable(declaration)
        }

        override fun visitBlock(expression: IrBlock) {
            if (expression.origin == IrStatementOrigin.SAFE_CALL) expression.statements.firstOrNull()?.let { safeReceivers += it }
            visitElement(expression)
        }

        /** A range expression, also of an earlier `val` (P-497: `val t = r`, `r.reversed()`, `r step 2`). */
        private fun isRange(e: IrExpression): Boolean = isRangeShape(e, shapes) || e is IrGetValue && e.symbol in candidates ||
            (isRangesFunction(e, "step") || isRangesFunction(e, "reversed")) && (e as IrCall).arguments[0]?.let(::isRange) == true

        override fun visitCall(expression: IrCall) {
            val use = useOf(expression)
            if (use != null) {
                reads = true
                val recv = expression.arguments[0] as? IrGetValue
                if (recv != null && recv.symbol in candidates) supported += recv
            } else if (takesRange(expression)) {
                for (a in expression.arguments) if (a is IrGetValue && a.symbol in candidates) { reads = true; supported += a }
                if (expression.arguments.any { it?.type?.fq() in RANGE_CLASSES }) reads = true
            }
            super.visitCall(expression)
        }

        override fun visitStringConcatenation(expression: IrStringConcatenation) {
            for (a in expression.arguments) {
                if (a.type.fq() !in RANGE_CLASSES) continue
                reads = true
                if (a is IrGetValue && a.symbol in candidates) supported += a
            }
            super.visitStringConcatenation(expression)
        }

        override fun visitGetValue(expression: IrGetValue) {
            val c = candidates[expression.symbol] ?: return
            if (expression !in supported && c.badUse == null) c.badUse = expression
        }
    }

    private class Rewriter(private val file: IrFile, private val ctx: GoktContext, private val lib: RangeLib, private val scan: Scan, private val inlined: Boolean) : IrElementTransformerVoid() {
        private val kit = IrKit(ctx)
        private val shapes = RangeShapes(ctx, "of a range value") { at, message -> report(at, message) }
        private val quiet = RangeShapes(ctx, "") { _, _ -> }
        private val values = HashMap<IrValueSymbol, RangeValue>() // lookups only
        private val parents = ArrayList<IrDeclarationParent>().apply { add(file) }

        override fun visitFunction(declaration: IrFunction): IrStatement {
            parents += declaration
            try { return super.visitFunction(declaration) } finally { parents.removeAt(parents.size - 1) }
        }

        override fun visitClass(declaration: IrClass): IrStatement {
            parents += declaration
            try { return super.visitClass(declaration) } finally { parents.removeAt(parents.size - 1) }
        }

        override fun visitBlockBody(body: IrBlockBody): IrBody {
            statements(body.statements)
            return body
        }

        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            statements(expression.statements)
            return expression
        }

        /** Lowers [list] in order; a supported range `val` becomes the evaluation of its bounds. */
        private fun statements(list: MutableList<IrStatement>) {
            val out = ArrayList<IrStatement>(list.size)
            for (s in list) {
                val c = (s as? IrVariable)?.let { scan.candidates[it.symbol] }
                if (c != null && c.badUse == null) out += lowerVal(c.variable) else out += s.transform(this, null) as IrStatement
            }
            list.clear()
            list.addAll(out)
        }

        private fun lowerVal(v: IrVariable): List<IrStatement> {
            val init = v.initializer!!.transform(this, null) // a range read inside a bound (`val r2 = r.first..r.last`) first
            v.initializer = init
            if (!isRangeShape(init, quiet)) return listOf(v) // `val t = r` of an `r` that is not rewritten, whose reads are reported
            if (shapes.progression(init) == null) { scan.candidates[v.symbol]?.reported = true; return listOf(v) } // reported (a non-constant step, ...)
            val temps = ArrayList<IrVariable>()
            val template = spill(init, v.parent, temps)
            values[v.symbol] = RangeValue(template)
            return temps
        }

        /** Every read of a rewritten `val` is its range expression over the evaluated bounds. */
        override fun visitGetValue(expression: IrGetValue): IrExpression = values[expression.symbol]?.template?.deepCopyWithSymbols() ?: expression

        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            if (isEquality(expression)) return equality(expression) ?: expression
            if (isConcat(expression)) {
                expression.arguments[1]?.let(::text)?.let { expression.arguments[1] = it }
                return expression
            }
            if (expression.symbol.owner.name.asString() == "contains" && takesRange(expression)) {
                // `i in xs.indices` is `i in 0 until xs.size` ([RangeContainsLowering])
                val indices = (expression.arguments[0] as? IrCall)?.takeIf { it.type.fq() in RANGE_CLASSES }?.let(quiet::indicesOf)
                if (indices != null) expression.arguments[0] = until(indices.first, indices.last, expression.arguments[0]!!)
                return expression
            }
            if (isPrint(expression)) {
                expression.arguments[0]?.let(::text)?.let { expression.arguments[0] = it }
                return expression
            }
            val use = useOf(expression) ?: return expression
            val recv = expression.arguments[0]!!
            // `for (i in r)` and `r.count()` (an inlined loop over `r`) of a range that is not rewritten keep the diagnostic of ForLoopsLowering
            if (use == Use.FOR) return expression
            if (!isRangeShape(recv, quiet)) {
                if (use != Use.COUNT) unsupported(expression, use, recv)
                return expression
            }
            return withBounds(recv) { compute(use, it, expression) } ?: expression
        }

        override fun visitStringConcatenation(expression: IrStringConcatenation): IrExpression {
            expression.transformChildrenVoid(this)
            for ((i, a) in expression.arguments.withIndex()) text(a)?.let { expression.arguments[i] = it }
            return expression
        }

        /** [make] of the bounds of the range expression [range]; the ones that are not [trivial] are evaluated first, into temporaries of a value block. Null (reported) without a value. */
        private fun withBounds(range: IrExpression, make: (Prog) -> IrExpression?): IrExpression? {
            if (shapes.progression(range) == null) return null // reported
            val temps = ArrayList<IrVariable>()
            val template = spill(range, parents.last(), temps)
            val result = make(quiet.progression(template) ?: error("P-440: a range lost its shape")) ?: return null
            if (temps.isEmpty()) return result
            return IrBlockImpl(range.startOffset, range.endOffset, result.type, null, temps + result)
        }

        /** P-497: the text of the range expression [e]; null when [e] is none (or its text could not be made, reported). */
        private fun text(e: IrExpression): IrExpression? =
            if (isRangeShape(e, quiet)) withBounds(e) { value(Use.TEXT, it, e) ?: null.also { _ -> report(e, "the text of this range: its bounds could not be read") } } else null

        /**
         * P-497: `a == b` of two range expressions, as Kotlin's `equals`: both empty, or the same first and last element (and step). An `IntRange` is only equal to an `IntRange`
         * (`(1..5) == (1..5 step 1)` is false), an `IntProgression` to either. Null when a side is no range expression.
         */
        private fun equality(call: IrCall): IrExpression? {
            val a = call.arguments[0]!!
            val b = call.arguments[1]!!
            for (x in listOf(a, b)) if (!isRangeShape(x, quiet)) {
                report(x, "`==` of a range that is not written at the call or kept in a local `val`: a range is no Go value (supported: $SUPPORTED)")
                return null
            }
            fun isRange(e: IrExpression) = e.type.fq()!!.endsWith("Range")
            val leftRange = isRange(a)
            val rightRange = isRange(b)
            val sameElements = a.type.fq()!!.removeSuffix("Range").removeSuffix("Progression") == b.type.fq()!!.removeSuffix("Range").removeSuffix("Progression")
            return withBounds(a) { l ->
                withBounds(b) { r ->
                    if (!sameElements || leftRange && !rightRange) return@withBounds kit.bool(false, call)
                    fun same(use: Use): IrExpression? = eq(value(use, l, call) ?: return null, value(use, r, call) ?: return null, call)
                    val empty = and(value(Use.IS_EMPTY, l, call) ?: return@withBounds null, value(Use.IS_EMPTY, r, call) ?: return@withBounds null, call)
                    val ends = and(same(Use.FIRST) ?: return@withBounds null, same(Use.LAST) ?: return@withBounds null, call)
                    or(empty, if (leftRange) ends else and(ends, same(Use.STEP) ?: return@withBounds null, call), call)
                }
            }
        }

        private fun eq(l: IrExpression, r: IrExpression, at: IrElement): IrExpression {
            val x = constOf(l)
            val y = constOf(r)
            if (x != null && y != null) return kit.bool(x == y, at)
            if (identical(l, r)) return kit.bool(true, at) // P-721
            return IrCallImpl(at.startOffset, at.endOffset, ctx.irBuiltIns.booleanType, kit.eqeq, 0, IrStatementOrigin.EQEQ, null).also { it.arguments[0] = l; it.arguments[1] = r }
        }

        private fun and(l: IrExpression, r: IrExpression, at: IrElement): IrExpression =
            when {
                boolOf(l) == true -> r
                boolOf(r) == true -> l
                boolOf(l) == false || boolOf(r) == false || contradict(l, r) -> kit.bool(false, at)
                identical(l, r) -> l
                else -> kit.and(l, r, at)
            }

        private fun or(l: IrExpression, r: IrExpression, at: IrElement): IrExpression =
            when { boolOf(l) == false -> r; boolOf(r) == false -> l; boolOf(l) == true || boolOf(r) == true -> kit.bool(true, at); else -> kit.or(l, r, at) }

        private fun boolOf(e: IrExpression): Boolean? = (e as? IrConst)?.value as? Boolean

        /**
         * P-721: true when [a] and [b] are the same expression over the bounds, which has no effect and one value: `go vet` rejects `1 > n && 1 > n` (`redundant and`).
         * Only the forms of a bound ([trivial]) and of what is computed from bounds; false for anything else.
         */
        private fun identical(a: IrExpression, b: IrExpression): Boolean = when (a) {
            is IrConst -> b is IrConst && a.kind == b.kind && a.value == b.value
            is IrGetValue -> b is IrGetValue && a.symbol == b.symbol
            is IrTypeOperatorCall -> b is IrTypeOperatorCall && a.operator == b.operator && a.typeOperand == b.typeOperand && identical(a.argument, b.argument)
            is IrCall -> b is IrCall && a.symbol == b.symbol && a.arguments.size == b.arguments.size &&
                a.arguments.indices.all { i -> a.arguments[i]?.let { x -> b.arguments[i]?.let { identical(x, it) } } ?: (b.arguments[i] == null) }
            else -> false
        }

        /** P-721: `x == 1 && x == 2`, which `go vet` rejects too (`suspect and`): `(x..x) == (1..2)`. */
        private fun contradict(l: IrExpression, r: IrExpression): Boolean {
            fun comparison(e: IrExpression): Pair<IrExpression, Any>? {
                val call = (e as? IrCall)?.takeIf { it.symbol == kit.eqeq } ?: return null
                val x = call.arguments[0]!!
                val y = call.arguments[1]!!
                return constOf(y)?.let { x to it } ?: constOf(x)?.let { y to it }
            }
            val a = comparison(l) ?: return false
            val b = comparison(r) ?: return false
            return a.second != b.second && identical(a.first, b.first)
        }

        // ------------------------------------------------------------ bounds

        /**
         * Replaces each bound of the range expression [e] (in Kotlin's evaluation order: receiver, then argument, the inner range of `step` / `reversed()`
         * first) that is not [trivial] by the read of a new temporary added to [temps]. `xs.indices` becomes `0 until <size>`. Returns the expression.
         */
        private fun spill(e: IrExpression, parent: IrDeclarationParent, temps: MutableList<IrVariable>): IrExpression {
            fun leaf(x: IrExpression): IrExpression {
                if (trivial(x)) return x
                val t = buildVariable(parent, x.startOffset, x.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, RANGE_BOUND, x.type, isVar = false)
                t.initializer = x
                temps += t
                return kit.read(t, x)
            }
            val call = e as IrCall
            val args = call.arguments
            if (simpleRange(e) != null) {
                args[0] = leaf(args[0]!!)
                args[1] = leaf(args[1]!!)
                return call
            }
            quiet.indicesOf(call)?.let { p -> return until(p.first, leaf(p.last), call) }
            when {
                isRangesFunction(e, "downTo") -> { args[0] = leaf(args[0]!!); args[1] = leaf(args[1]!!) }
                isRangesFunction(e, "step") -> { args[0] = spill(args[0]!!, parent, temps); args[1] = leaf(args[1]!!) }
                isRangesFunction(e, "reversed") -> args[0] = spill(args[0]!!, parent, temps)
            }
            return call
        }

        /** `first until last` of two `Int`s (`Int.rangeUntil`), the range of `xs.indices` with its size read once. */
        private fun until(first: IrExpression, last: IrExpression, at: IrElement): IrExpression {
            val f = ctx.irBuiltIns.intClass.owner.functions.first { it.name.asString() == "rangeUntil" && it.parameters.size == 2 && it.parameters[1].type.fq() == "kotlin.Int" }
            val call = IrCallImpl(at.startOffset, at.endOffset, f.returnType, f.symbol, 0, IrStatementOrigin.RANGE_UNTIL, null)
            call.arguments[0] = first
            call.arguments[1] = last
            return call
        }

        /**
         * A bound that may be evaluated where it is read instead of at the `val`: it has no effect, cannot throw and reads nothing that changes. A constant, a
         * read of a `val` or parameter, `+ - *` of such, the `size` of an array or the `length` of a string that is such a read.
         */
        private fun trivial(e: IrExpression): Boolean = when (e) {
            is IrConst -> true
            is IrGetValue -> (e.symbol.owner as? IrVariable)?.isVar != true
            is IrCall -> {
                val f = e.symbol.owner
                val name = f.name.asString()
                val owner = (f.parent as? IrClass)?.kotlinFqName?.asString()
                val recv = e.arguments.getOrNull(0)
                when {
                    owner in Elem.entries.map { it.fq } && name in ARITHMETIC -> e.arguments.all { it != null && trivial(it) }
                    name == "<get-size>" && owner in FIXED_SIZE && e.arguments.size == 1 -> recv != null && trivial(recv)
                    name == "<get-length>" && owner == "kotlin.String" && e.arguments.size == 1 -> recv != null && trivial(recv)
                    else -> false
                }
            }
            else -> false
        }

        // ------------------------------------------------------------ values

        /** The value of [use] of the range [prog] (its bounds trivial or temporaries), at the read [at]; null (reported) when it cannot be made. */
        private fun compute(use: Use, prog: Prog, at: IrCall): IrExpression? =
            value(use, prog, at) ?: null.also { report(at, "`${use.text}` of this range: its bounds could not be read (${TypeMapper.typeText(prog.first.type)} .. ${TypeMapper.typeText(prog.last.type)})") }

        private fun value(use: Use, prog: Prog, at: IrElement): IrExpression? {
            val elem = Elem.entries.firstOrNull { it.fq == prog.first.type.fq() }
            if (elem == null || prog.last.type.fq() != elem.fq) return null
            val signed = if (prog.down) -prog.step else prog.step
            // Kotlin: `a until b` is `a..b - 1`, and the empty range `1..0` when b is the minimum of the type
            val emptyUntil = prog.until != null && constOf(prog.until) == elem.min
            // P-649: a bound b in a variable that may hold that minimum: `rt.UntilFirst(a, b)`, `rt.UntilLast(b)` make that choice at run time
            val b = prog.until
            fun untilFirst(a: IrExpression): IrExpression? = intrinsic("untilFirst", elem, at, a.deepCopyWithSymbols(), b!!.deepCopyWithSymbols())
            fun untilLast(): IrExpression? = intrinsic("untilLast", elem, at, b!!.deepCopyWithSymbols())
            fun first(): IrExpression = when {
                emptyUntil -> const(elem, if (prog.down) 0 else 1, at)
                b == null -> prog.first.deepCopyWithSymbols()
                else -> (if (prog.down) untilLast() else untilFirst(prog.first)) ?: prog.first.deepCopyWithSymbols()
            }
            fun lastBound(): IrExpression? = when {
                emptyUntil -> const(elem, if (prog.down) 1 else 0, at)
                b != null -> if (prog.down) untilFirst(prog.last) else untilLast()
                !prog.exclusive -> prog.last.deepCopyWithSymbols()
                else -> constOf(prog.last)?.let { const(elem, it - 1, at) } ?: shapes.minusOne(prog.last.deepCopyWithSymbols())
            }
            fun stepConst(): IrExpression = if (elem == Elem.LONG) const(Elem.LONG, signed, at) else const(Elem.INT, signed, at)
            val f = constOf(first())
            val l = lastBound()?.let(::constOf)
            return when (use) {
                Use.FIRST -> first()
                Use.STEP -> stepConst()
                Use.LAST -> when {
                    prog.step == 1L -> lastBound()
                    f != null && l != null -> const(elem, progressionLast(f, l, signed), at)
                    else -> intrinsic("progressionLast", elem, at, first(), lastBound() ?: return null, stepConst())
                }
                Use.IS_EMPTY -> when {
                    f != null && l != null -> kit.bool(if (prog.down) f < l else f > l, at).also { if (inlined) ctx.decidedInInlinedBody += it }
                    // `a until b` compares with b itself: no `b - 1` that could wrap
                    b != null && prog.down && !emptyUntil -> kit.cmp(Cmp.GE, prog.last.deepCopyWithSymbols(), b.deepCopyWithSymbols(), at)
                    prog.down -> kit.cmp(Cmp.LT, first(), prog.last.deepCopyWithSymbols(), at)
                    prog.exclusive && !emptyUntil -> kit.cmp(Cmp.GE, prog.first.deepCopyWithSymbols(), prog.last.deepCopyWithSymbols(), at)
                    else -> kit.cmp(Cmp.GT, first(), lastBound() ?: return null, at)
                }
                Use.COUNT -> {
                    val n = if (f != null && l != null) progressionSize(f, l, signed) else null
                    if (n != null) const(Elem.INT, n, at)
                    // the same number of elements downwards
                    else if (b != null) intrinsic("untilLen", elem, at, (if (prog.down) prog.last else prog.first).deepCopyWithSymbols(), b.deepCopyWithSymbols(), if (elem == Elem.LONG) const(Elem.LONG, prog.step, at) else const(Elem.INT, prog.step, at))
                    else intrinsic("rangeLen", elem, at, first(), lastBound() ?: return null, stepConst())
                }
                Use.TEXT -> {
                    // `IntRange`: `1..5`; `IntProgression`: `1..9 step 2`, `5 downTo 1 step 1`, with the last element that the progression reaches
                    val parts = ArrayList<IrExpression>()
                    parts += first()
                    parts += textOf(if (prog.down) " downTo " else "..", at)
                    parts += value(Use.LAST, prog, at) ?: return null
                    if ((prog.at as? IrExpression)?.type?.fq()?.endsWith("Progression") == true) parts += textOf(" step ${prog.step}", at)
                    concatenation(parts, at)
                }
                Use.FOR -> null
            }
        }

        private fun textOf(s: String, at: IrElement): IrExpression = irConst(at.startOffset, at.endOffset, ctx.irBuiltIns.stringType, IrConstKind.String, s)

        /** The parts as one text; constants are joined, and all constants are one constant. */
        private fun concatenation(parts: List<IrExpression>, at: IrElement): IrExpression {
            val out = ArrayList<IrExpression>()
            for (p in parts) {
                val c = (p as? IrConst)?.value?.toString()
                val before = (out.lastOrNull() as? IrConst)?.value as? String
                when {
                    c == null -> out += p
                    before != null -> out[out.size - 1] = textOf(before + c, at)
                    else -> out += textOf(c, at)
                }
            }
            return out.singleOrNull() ?: IrStringConcatenationImpl(at.startOffset, at.endOffset, ctx.irBuiltIns.stringType, out)
        }

        private fun intrinsic(name: String, elem: Elem, at: IrElement, vararg args: IrExpression): IrExpression? {
            val f = lib[name, elem.fq] ?: return null
            val call = IrCallImpl(at.startOffset, at.endOffset, f.owner.returnType, f, 0, null, null)
            for ((i, a) in args.withIndex()) call.arguments[i] = a
            return call
        }

        /** A constant of [elem]; an `Int` beyond 32 bits is a `Long`-kind constant of type `Int`, as the bridge makes them (S0-09a). */
        private fun const(elem: Elem, v: Long, at: IrElement): IrExpression = when (elem) {
            Elem.INT -> if (v == v.toInt().toLong()) irConst(at.startOffset, at.endOffset, ctx.irBuiltIns.intType, IrConstKind.Int, v.toInt())
            else irConst(at.startOffset, at.endOffset, ctx.irBuiltIns.intType, IrConstKind.Long, v)
            Elem.LONG -> irConst(at.startOffset, at.endOffset, ctx.irBuiltIns.longType, IrConstKind.Long, v)
            Elem.CHAR -> irConst(at.startOffset, at.endOffset, ctx.irBuiltIns.charType, IrConstKind.Char, v.toInt().toChar())
        }

        // ------------------------------------------------------------ diagnostics

        private fun unsupported(at: IrCall, use: Use, recv: IrExpression) {
            val c = (recv as? IrGetValue)?.let { scan.candidates[it.symbol] }
            if (c != null && c.reported) return
            val bad = c?.badUse
            if (c != null && bad != null) {
                c.reported = true
                val name = c.variable.name.asString()
                report(bad, "the range `$name` used as a value (a range is no Go value: a local `val $name = a..b` may be read as `$name.first`, `$name.last`, `$name.step`, " +
                    "in `for (i in $name)`, `x in $name`, a text and as the receiver of a collection function such as `$name.map { }`, but not passed on or kept)")
                return
            }
            val owner = (recv as? IrGetValue)?.symbol?.owner
            val what = when {
                recv.type.fq()?.let { it.startsWith("kotlin.ranges.U") } == true -> "an unsigned range"
                owner is IrValueParameter -> "the parameter `${owner.name}`"
                owner is IrVariable && owner.isVar -> "the `var ${owner.name}`"
                owner is IrVariable -> "the local `${owner.name}`, which is not initialised with a range expression"
                else -> "a range that is not written at the call or kept in a local `val`"
            }
            report(at, "`${use.text}` of $what: a range is no Go value (supported: $SUPPORTED)")
        }

        /**
         * P-780: a range kept as `Iterable<Int>?`, `Iterable<Any>`, ... or the receiver of `?.`, read as a value: no diagnostic of a later pass points at the read.
         * Such a `val` keeps its range expression, so it does not compile anyway.
         */
        fun reportWidened() {
            val bad = scan.candidates.values.filter { it.badUse != null && (it.widened || it.safeCall) }.sortedBy { it.badUse!!.startOffset }
            for (c in bad) {
                c.reported = true
                report(
                    c.badUse!!,
                    if (!c.widened) "`?.` on a range: a range is never null and is no Go value, so leave out the `?`: `(a..b).count()`"
                    else "the range `${c.name}`, declared as `${TypeMapper.typeText(c.declared)}`, used as a value (a range is no Go value): declare it without a type, `val ${c.name} = from..to`, " +
                        "and read it without `?.` or `!!`, or make a list of it: `(from..to).toList()`",
                )
            }
        }

        private fun report(at: IrElement, message: String) {
            val fe = file.fileEntry
            val line = if (at.startOffset >= 0) fe.getLineNumber(at.startOffset) + 1 else 0
            val col = if (at.startOffset >= 0) fe.getColumnNumber(at.startOffset) + 1 else 0
            ctx.diagnostics.report(GoktDiagnostic(fe.name, line, col, "unsupported: $message"))
        }
    }
}

private val VALUE_CLASSES = setOf(
    "kotlin.ranges.IntRange", "kotlin.ranges.IntProgression", "kotlin.ranges.LongRange", "kotlin.ranges.LongProgression",
    "kotlin.ranges.CharRange", "kotlin.ranges.CharProgression",
)

/** True for a range expression of a shape [RangeShapes] reads (its step not checked yet), of an `Int`, `Long` or `Char` range. */
private fun isRangeShape(e: IrExpression, shapes: RangeShapes): Boolean {
    if (e.type.fq() !in VALUE_CLASSES) return false
    if (simpleRange(e) != null) return true
    val call = e as? IrCall ?: return false
    val args = call.arguments
    return when {
        call.symbol.owner.name.asString() == "<get-indices>" ->
            (call.symbol.owner.parent as? IrPackageFragment)?.packageFqName?.asString()?.let { it == "kotlin" || it.startsWith("kotlin.") } == true && shapes.indicesOf(call) != null
        isRangesFunction(e, "downTo") -> args.size == 2
        isRangesFunction(e, "step") -> args.size == 2 && args[0]?.let { isRangeShape(it, shapes) } == true
        isRangesFunction(e, "reversed") -> args.size == 1 && args[0]?.let { isRangeShape(it, shapes) } == true
        else -> false
    }
}

/**
 * P-780: a local `val` of a range expression declared as a supertype (`val r: Iterable<Int> = a..b`) gets the class of the range, as `val r = a..b` has it,
 * so every read that the range passes know works: the calls stay the ones of the declared type.
 *
 * P-779: `(a..b) as Iterable<Int>` (also `as?`, `as Iterable<Int>?`, `as IntProgression`) always succeeds, and the range written as its operand is what a
 * `val r: Iterable<Int> = a..b` or the read of it gets: the cast is left out, so the passes that read a range apart see the range itself. A range cast to
 * any other type (`Any`, `ClosedRange<Int>`) would be a Go value, which a range never is: reported here, with what can be written instead. Runs before
 * [NullableRangeLowering], whose safe calls may have such a cast as their receiver.
 */
class RangeCastLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val typeSystem = IrTypeSystemContextImpl(ctx.irBuiltIns)
        for (file in module.files) {
            if (!UserCode.isUser(file)) continue
            val shapes = RangeShapes(ctx, "") { _, _ -> }
            val retyped = HashSet<IrValueSymbol>() // lookups only
            file.transformChildrenVoid(object : IrElementTransformerVoid() {
                override fun visitVariable(declaration: IrVariable): IrStatement {
                    declaration.transformChildrenVoid(this)
                    val init = declaration.initializer ?: return declaration
                    if (declaration.isVar || !isRangeShape(init, shapes) && !isRangeVal(init)) return declaration
                    if (!isViewOf(declaration.type, init.type)) return declaration
                    declaration.type = init.type
                    retyped += declaration.symbol
                    return declaration
                }

                override fun visitGetValue(expression: IrGetValue): IrExpression =
                    if (expression.symbol !in retyped) expression
                    else IrGetValueImpl(expression.startOffset, expression.endOffset, expression.symbol.owner.type, expression.symbol, expression.origin)

                private fun isRangeVal(e: IrExpression): Boolean =
                    e is IrGetValue && e.type.fq() in VALUE_CLASSES && (e.symbol.owner as? IrVariable)?.isVar == false

                /** P-780: true when [declared] is a supertype of the range [range] with the same elements: `Iterable<Int>` or `IntProgression` of an `IntRange`, not `Iterable<Any>`. */
                private fun isViewOf(declared: IrType, range: IrType): Boolean {
                    if (declared.isMarkedNullable() || declared.fq() == range.fq() || declared.fq() !in CAST_TARGETS || !range.isSubtypeOf(declared, typeSystem)) return false
                    if (declared.fq() != "kotlin.collections.Iterable") return true
                    val element = ((declared as IrSimpleType).arguments.single() as? IrTypeProjection)?.type?.fq()
                    return element != null && element == range.fq()!!.removePrefix("kotlin.ranges.").removeSuffix("Range").removeSuffix("Progression").let { "kotlin.$it" }
                }

                override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
                    expression.transformChildrenVoid(this)
                    // `r.toString()` of an `Iterable<Int>` casts its receiver to `Any`: the read of a range has no such cast
                    val read = expression.argument
                    if (expression.operator == IrTypeOperator.IMPLICIT_CAST && read is IrGetValue && read.symbol in retyped && expression.typeOperand.isAny()) return read
                    if (expression.operator != IrTypeOperator.CAST && expression.operator != IrTypeOperator.SAFE_CAST) return expression
                    val range = expression.argument
                    if (!isRangeShape(range, shapes)) return expression
                    val target = expression.typeOperand.makeNotNull()
                    if (target.fq() in CAST_TARGETS && range.type.isSubtypeOf(target, typeSystem)) return range
                    val fe = file.fileEntry
                    val at = expression.startOffset
                    ctx.diagnostics.report(
                        GoktDiagnostic(
                            fe.name, if (at >= 0) fe.getLineNumber(at) + 1 else 0, if (at >= 0) fe.getColumnNumber(at) + 1 else 0,
                            "unsupported: a range cast to `${TypeMapper.typeText(target)}`: a range is no Go value. Leave the cast out and read the range " +
                                "(`(a..b).first`, `(a..b).last`, `x in a..b`), or make a value of it: `(a..b).toList()`, `(a..b).toString()`",
                        ),
                    )
                    return expression
                }
            })
        }
    }

    private companion object {
        /** The supertypes of a range (and the range class itself) that a range written as their value can have. */
        val CAST_TARGETS = VALUE_CLASSES + "kotlin.collections.Iterable"
    }
}

/** The value of an `Int` / `Long` / `Char` constant (a `Char` as its code), or null. */
private fun constOf(e: IrExpression): Long? = when (val v = (e as? IrConst)?.value) {
    is Int -> v.toLong()
    is Long -> v
    is Char -> v.code.toLong()
    else -> null
}

/** Kotlin's `getProgressionLastElement(start, end, step)` (step != 0): the remainders are taken apart, so `end - start` never overflows. */
internal fun progressionLast(start: Long, end: Long, step: Long): Long {
    fun mod(a: Long, b: Long): Long = (a % b).let { if (it >= 0) it else it + b }
    fun differenceModulo(a: Long, b: Long, c: Long): Long = mod(mod(a, c) - mod(b, c), c)
    return if (step > 0) (if (start >= end) end else end - differenceModulo(end, start, step))
    else (if (start <= end) end else end + differenceModulo(start, end, -step))
}

/** The number of elements of `start`, `start + step`, ... up to `end` ([step] < 0: down), or null when it is beyond `Int` (64 bit, D1; Kotlin's `count()` throws then). */
internal fun progressionSize(start: Long, end: Long, step: Long): Long? {
    if (if (step > 0) start > end else start < end) return 0
    val span = java.math.BigInteger.valueOf(end).subtract(java.math.BigInteger.valueOf(start)).abs()
    val n = span.divide(java.math.BigInteger.valueOf(step).abs()).add(java.math.BigInteger.ONE)
    return if (n.bitLength() < 64) n.toLong() else null
}

/** The IR name of the bound temporaries of [RangeValueLowering] until [RangeBoundTemps] has seen them; the expression lowering names every temporary `_t<n>`. */
private val RANGE_BOUND = Name.identifier("_t_range_bound")
private val TEMP = Name.identifier("_t")

/**
 * P-440: a bound temporary of [RangeValueLowering] that no expression reads (a bound only evaluated for its effect: `val r = 0 until f(); r.first`, or a read
 * that an inlined constant condition dropped, [InlinedConstantConditions]) becomes the statement of its initializer, or nothing when that has no effect: Go
 * refuses an unused variable, and S1-11 never adds `_ = x` for a compiler temporary (one is always read). Runs right after [InlinedConstantConditions]: the
 * temporaries are made before the inliner, whose copies keep their name, so the name marks them until here; then they are plain `_t` temporaries.
 */
class RangeBoundTemps : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val kit = IrKit(ctx)
        val unit: IrType = ctx.irBuiltIns.unitType
        for (file in module.files) {
            if (!UserCode.isUser(file)) continue
            val bounds = ArrayList<IrVariable>()
            val read = HashSet<IrValueSymbol>() // lookups only
            file.acceptVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitVariable(declaration: IrVariable) {
                    if (declaration.name == RANGE_BOUND && declaration.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) bounds += declaration
                    super.visitVariable(declaration)
                }
                override fun visitGetValue(expression: IrGetValue) { read += expression.symbol }
            })
            if (bounds.isEmpty()) continue
            val unread = bounds.filter { it.symbol !in read }.toHashSet() // lookups only (identity)
            for (v in bounds) v.name = TEMP
            if (unread.isEmpty()) continue
            fun replace(list: MutableList<IrStatement>) {
                if (list.none { it in unread }) return
                val out = ArrayList<IrStatement>(list.size)
                for (s in list) {
                    if (s !is IrVariable || s !in unread) { out += s; continue }
                    val e = s.initializer!!
                    val dequeSize = e is IrCall && e.symbol.owner.name.asString() == "<get-size>" && e.arguments[0].let { it != null && TypeMapper.isArrayDeque(it.type) && kit.isPure(it) } // P-877
                    if (!dequeSize && !kit.isPure(e)) out += IrTypeOperatorCallImpl(e.startOffset, e.endOffset, unit, IrTypeOperator.IMPLICIT_COERCION_TO_UNIT, unit, e)
                }
                list.clear()
                list.addAll(out)
            }
            file.transformChildrenVoid(object : IrElementTransformerVoid() {
                override fun visitBlockBody(body: IrBlockBody): IrBody {
                    body.transformChildrenVoid(this)
                    replace(body.statements)
                    return body
                }

                override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
                    expression.transformChildrenVoid(this)
                    replace(expression.statements)
                    return expression
                }
            })
        }
    }
}
