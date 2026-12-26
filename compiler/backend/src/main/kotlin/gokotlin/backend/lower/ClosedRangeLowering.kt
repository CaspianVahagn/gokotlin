package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-503: a range of `Double`, `Float`, `String` or another `Comparable` (`a..b`, `a..<b`) is no Go value, as the other ranges. Runs after [ReturnableBlocks], so that
 * what the stdlib's inlined `coerceIn(range)` reads of its range is here too:
 *
 * - `x in a..b` is `x >= a && x <= b`, `x !in a..b` its negation (`!(...)` for floating point, where NaN is in no range), `..<` with `<`.
 * - a local `val r = a..b` whose every read is `x in r`, `r.start`, `r.endInclusive`, `r.endExclusive`, `r.isEmpty()`, `r.toString()`, `"$r"` or `println(r)` is its
 *   two bounds, evaluated at its place; the same reads of a range written at the call.
 *
 * Anything else that would make the range a value is reported.
 */
class ClosedRangeLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) {
            if (!UserCode.isUser(file)) continue
            val scan = Scan().also { file.acceptVoid(it) }
            if (!scan.ranges) continue
            val rewriter = Rewriter(IrKit(ctx), ctx, file, scan)
            file.transformChildrenVoid(rewriter)
            if (!ctx.diagnostics.hasErrors) rewriter.reportRest()
        }
    }

    private companion object {
        val TYPES = setOf("kotlin.ranges.ClosedRange", "kotlin.ranges.ClosedFloatingPointRange", "kotlin.ranges.OpenEndRange")
        /** True for the call `a..b` / `a..<b` that makes one of [TYPES]. */
        fun isRange(e: IrExpression): Boolean {
            val c = e as? IrCall ?: return false
            val f = c.symbol.owner
            return c.arguments.size == 2 && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.ranges" &&
                f.name.asString().let { it == "rangeTo" || it == "rangeUntil" } && c.type.fq() in TYPES
        }

        /** The member of a closed range that [call] is (`contains`, `isEmpty`, `toString`, `<get-start>`, ...), or null. */
        fun memberOf(call: IrCall): String? {
            val f = call.symbol.owner
            val owner = (f.parent as? IrClass)?.kotlinFqName?.asString() ?: return null
            if (call.arguments.firstOrNull()?.type?.fq() !in TYPES || owner !in TYPES && owner != "kotlin.Any") return null
            return f.name.asString()
        }

        fun isPrint(call: IrCall): Boolean {
            val f = call.symbol.owner
            return call.arguments.size == 1 && f.name.asString().let { it == "println" || it == "print" } && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.io"
        }

        /**
         * P-650: true for the range of a type parameter that the inliner replaced with `Double` or `Float`, made by the generic `T.rangeTo`: Kotlin orders it by `compareTo`
         * (NaN is the greatest, `-0.0` is less than `0.0`). The range of two operands that Kotlin knows as Doubles compares as IEEE.
         */
        fun byCompareTo(range: IrCall): Boolean = range.symbol.owner.typeParameters.isNotEmpty() && range.arguments[0]!!.type.fq().let { it == "kotlin.Double" || it == "kotlin.Float" }

        val READS = setOf("contains", "isEmpty", "toString", "<get-start>", "<get-endInclusive>", "<get-endExclusive>")
    }

    /** The local `val`s that hold a range and are only read in the supported ways. */
    private class Scan : IrVisitorVoid() {
        val candidates = LinkedHashMap<IrValueSymbol, IrElement?>() // the first unsupported read; lookups only
        private val supported = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrGetValue, Boolean>())
        var ranges = false

        override fun visitElement(element: IrElement) = element.acceptChildren(this, null)

        override fun visitVariable(declaration: IrVariable) {
            val init = declaration.initializer
            if (!declaration.isVar && init != null && isRange(init)) candidates[declaration.symbol] = null
            super.visitVariable(declaration)
        }

        override fun visitCall(expression: IrCall) {
            if (isRange(expression)) ranges = true
            if (memberOf(expression) in READS || isPrint(expression)) (expression.arguments[0] as? IrGetValue)?.let { supported += it }
            super.visitCall(expression)
        }

        override fun visitStringConcatenation(expression: IrStringConcatenation) {
            for (a in expression.arguments) if (a is IrGetValue) supported += a
            super.visitStringConcatenation(expression)
        }

        override fun visitGetValue(expression: IrGetValue) {
            if (expression.symbol in candidates && expression !in supported && candidates[expression.symbol] == null) candidates[expression.symbol] = expression
        }
    }

    /** The bounds of a range, stable expressions that may be repeated. */
    private class Bounds(val start: IrExpression, val end: IrExpression, val open: Boolean, val byCompareTo: Boolean)

    private class Rewriter(private val kit: IrKit, private val ctx: GoktContext, private val file: IrFile, private val scan: Scan) : IrElementTransformerVoid() {
        private val values = HashMap<IrValueSymbol, Bounds>() // lookups only
        private val parents = ArrayList<IrDeclarationParent>().apply { add(file) }

        override fun visitFunction(declaration: IrFunction): IrStatement {
            parents += declaration
            try { return super.visitFunction(declaration) } finally { parents.removeAt(parents.size - 1) }
        }

        override fun visitBlockBody(body: IrBlockBody): IrBody {
            statements(body.statements)
            return body
        }

        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            statements(expression.statements)
            return expression
        }

        private fun statements(list: MutableList<IrStatement>) {
            val out = ArrayList<IrStatement>(list.size)
            for (s in list) {
                val v = s as? IrVariable
                if (v == null || v.symbol !in scan.candidates) { out += s.transform(this, null) as IrStatement; continue }
                val bad = scan.candidates[v.symbol]
                if (bad != null) { report(bad); out += s; continue }
                val init = v.initializer!!.transform(this, null) as IrCall
                val start = bound(init.arguments[0]!!, out, always = false)
                val end = bound(init.arguments[1]!!, out, always = false)
                values[v.symbol] = Bounds(start, end, init.symbol.owner.name.asString() == "rangeUntil", byCompareTo(init))
            }
            list.clear()
            list.addAll(out)
        }

        /** [e], or a temporary for it in [out] when it must not be evaluated again. */
        private fun bound(e: IrExpression, out: MutableList<IrStatement>, always: Boolean): IrExpression {
            if (!always && (e is IrConst || kit.isStable(e))) return e
            val t = kit.temp(parents.last(), e)
            out += t
            return kit.read(t, e)
        }

        override fun visitCall(expression: IrCall): IrExpression {
            // `x !in r` is `not(r.contains(x))`
            val negated = expression.origin == IrStatementOrigin.NOT_IN && expression.symbol.owner.name.asString() == "not"
            val call = if (negated) expression.arguments.getOrNull(0) as? IrCall ?: expression else expression
            val member = memberOf(call)
            if (member != null) {
                val receiver = call.arguments[0]!!
                read(receiver, member, call, negated)?.let { return it }
            }
            if (isPrint(expression)) {
                val arg = expression.arguments[0]!!
                if (arg.type.fq() in TYPES) read(arg, "toString", expression, false)?.let { expression.arguments[0] = it; return expression }
            }
            return super.visitCall(expression)
        }

        override fun visitStringConcatenation(expression: IrStringConcatenation): IrExpression {
            for (i in expression.arguments.indices) {
                val a = expression.arguments[i]
                if (a.type.fq() in TYPES) read(a, "toString", a, false)?.let { expression.arguments[i] = it }
            }
            return super.visitStringConcatenation(expression)
        }

        /** The value of the member [member] of [receiver], a range written here or a rewritten `val`; null when it is neither. */
        private fun read(receiver: IrExpression, member: String, at: IrExpression, negated: Boolean): IrExpression? {
            if (member !in READS) return null
            val written = receiver.takeIf { isRange(it) } as? IrCall
            val known = (receiver as? IrGetValue)?.let { values[it.symbol] }
            if (written == null && known == null) return null
            val temps = ArrayList<IrStatement>()
            val x0 = if (member == "contains") (at as IrCall).arguments[1]!!.transform(this, null) else null
            val bounds = known?.let { Bounds(copy(it.start), copy(it.end), it.open, it.byCompareTo) } ?: run {
                val a = written!!.arguments[0]!!.transform(this, null)
                val b = written.arguments[1]!!.transform(this, null)
                // Kotlin evaluates a, b, then x; an operand without an effect stays where it is
                val pure = kit.isPure(a) && kit.isPure(b) && (x0 == null || kit.isPure(x0))
                Bounds(if (pure && (a is IrConst || a is IrGetValue)) a else bound(a, temps, always = false), if (pure && (b is IrConst || b is IrGetValue)) b else bound(b, temps, always = false), written.symbol.owner.name.asString() == "rangeUntil", byCompareTo(written))
            }
            val floating = !bounds.byCompareTo && bounds.start.type.fq().let { it == "kotlin.Double" || it == "kotlin.Float" }
            fun compare(op: Cmp, l: IrExpression, r: IrExpression, at: IrElement) = compare(op, l, r, at, bounds.byCompareTo)
            val result = when (member) {
                "<get-start>" -> bounds.start
                "<get-endInclusive>", "<get-endExclusive>" -> bounds.end
                "toString" -> IrStringConcatenationImpl(at.startOffset, at.endOffset, ctx.irBuiltIns.stringType,
                    listOf(bounds.start, IrConstImpl(at.startOffset, at.endOffset, ctx.irBuiltIns.stringType, IrConstKind.String, if (bounds.open) "..<" else ".."), bounds.end))
                "isEmpty" -> if (floating) {
                    // a NaN bound makes the range empty: `!(a <= b)`
                    not(compare(if (bounds.open) Cmp.LT else Cmp.LE, bounds.start, bounds.end, at) ?: return null, at)
                } else compare(if (bounds.open) Cmp.GE else Cmp.GT, bounds.start, bounds.end, at) ?: return null
                else -> {
                    val x = x0!!.let { if (it is IrConst || it is IrGetValue) it else bound(it, temps, always = true) }
                    if (negated && !floating) {
                        kit.or(compare(Cmp.LT, x, bounds.start, at) ?: return null, compare(if (bounds.open) Cmp.GE else Cmp.GT, copy(x), bounds.end, at) ?: return null, at)
                    } else {
                        val inside = kit.and(compare(Cmp.GE, x, bounds.start, at) ?: return null, compare(if (bounds.open) Cmp.LT else Cmp.LE, copy(x), bounds.end, at) ?: return null, at)
                        if (negated) not(inside, at) else inside
                    }
                }
            }
            if (temps.isEmpty()) return result
            return IrBlockImpl(at.startOffset, at.endOffset, result.type, null, temps + result)
        }

        /** `l <op> r`: the comparison of numbers, else `l.compareTo(r) <op> 0`, the shape fir2ir gives `a < b` of a `String` or a `Comparable`. */
        private fun compare(op: Cmp, l: IrExpression, r: IrExpression, at: IrElement, byCompareTo: Boolean): IrExpression? {
            val type = l.type
            if (!byCompareTo && type.fq().let { it != null && it != "kotlin.String" }) kit.cmp(op, l, r, at)?.let { return it }
            val cls = comparableClass(type) ?: return null
            val compareTo = cls.declarations.filterIsInstance<IrSimpleFunction>().firstOrNull { it.name.asString() == "compareTo" && it.parameters.size == 2 && (!byCompareTo || it.parameters[1].type.fq() == type.fq()) } ?: return null
            val call = IrCallImpl(at.startOffset, at.endOffset, ctx.irBuiltIns.intType, compareTo.symbol, 0, op.origin, null)
            call.arguments[0] = l
            call.arguments[1] = r
            val zero = IrConstImpl(at.startOffset, at.endOffset, ctx.irBuiltIns.intType, IrConstKind.Int, 0)
            return kit.cmp(op, call, zero, at)
        }

        private fun comparableClass(type: IrType): IrClass? {
            (type.classifierOrNull as? IrTypeParameterSymbol)?.let { p -> return p.owner.superTypes.firstNotNullOfOrNull { comparableClass(it) } }
            return type.classOrNull?.owner
        }

        private fun not(e: IrExpression, at: IrElement): IrExpression {
            val call = IrCallImpl(at.startOffset, at.endOffset, ctx.irBuiltIns.booleanType, ctx.irBuiltIns.booleanNotSymbol, 0, IrStatementOrigin.EXCL, null)
            call.arguments[0] = e
            return call
        }

        private fun copy(e: IrExpression): IrExpression = e.deepCopyWithSymbols()

        private fun report(at: IrElement) {
            val fe = file.fileEntry
            val line = if (at.startOffset >= 0) fe.getLineNumber(at.startOffset) + 1 else 0
            val col = if (at.startOffset >= 0) fe.getColumnNumber(at.startOffset) + 1 else 0
            ctx.diagnostics.report(GoktDiagnostic(fe.name, line, col,
                "unsupported: a range of Double, String or another Comparable is not a value; write it at the call (`x in a..b`) or keep it in a local `val` that is only read with `in`, `start`, `endInclusive`, `isEmpty()`, `coerceIn` and in text"))
        }

        /** Reports the ranges that are still calls: nothing in Go could hold them. */
        fun reportRest() {
            val left = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrCall, Boolean>())
            file.acceptVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitCall(expression: IrCall) {
                    if (isRange(expression) && left.add(expression)) report(expression)
                    super.visitCall(expression)
                }
            })
        }
    }
}
