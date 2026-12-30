package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrStringConcatenation
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-673 (Q1422): a range is no Go value (P-440), so neither is `xs?.indices`, a range that may be null. Where such a safe call is written at its use, the null test moves
 * to the receiver and the range stays an expression of its own, which [RangeValueLowering] and [ForLoopsLowering] read as any other:
 *
 * - `xs?.indices ?: return` (`throw`, `break`, `continue`) is `(xs ?: return).indices`: `for (i in xs?.indices ?: return)`, `val r = xs?.indices ?: return`, `i in (xs?.indices ?: return)`;
 * - `xs?.indices?.f()` is `xs?.(indices.f())`: one safe call that runs both (`xs?.indices?.forEach { }`, `xs?.indices?.last`);
 * - the text of `xs?.indices` (`println`, a string template, `"" + r`, `toString()`) is the text of the range in the safe call, `"null"` without a receiver.
 *
 * P-815: the first two also for `xs?.withIndex()`, whose view is then never made.
 *
 * The meaning is the same because the function of the range is not null and its receiver is read once, before anything else ([receiverRead]). Every other use of a range that may
 * be null (a local, a parameter, `== null`, another range after `?:`) keeps its diagnostic. The shapes are the blocks fir2ir makes for `?.` and `?:`, so this runs before the inliners, and
 * before [RegexLowering], which writes `m.range` out, and [RangeValueLowering].
 */
class NullableRangeLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) if (UserCode.isUser(file)) file.transformChildrenVoid(Rewriter(ctx))
    }

    /** `receiver?.selector`: [test] is the `if (tmp == null) null else selector` of the [block], [tmp] holds the receiver. */
    private class SafeCall(val block: IrBlock, val tmp: IrVariable, val test: IrWhen) {
        var selector: IrExpression
            get() = test.branches[1].result
            set(value) { test.branches[1].result = value }
    }

    private class Rewriter(ctx: GoktContext) : IrElementTransformerVoid() {
        private val stringType = ctx.irBuiltIns.stringType

        override fun visitBlock(expression: IrBlock): IrExpression {
            expression.transformChildrenVoid(this) // the innermost first: `xs?.indices?.reversed()?.forEach { }`
            return when (expression.origin) {
                IrStatementOrigin.ELVIS -> elvis(expression)
                // [UnitElvisLowering] has made one block of `xs?.indices?.last ?: 0` (a safe call that is 0 without a receiver) and of a discarded `xs?.indices?.forEach { } ?: none()` (no origin)
                IrStatementOrigin.SAFE_CALL, null -> chained(expression)
                else -> null
            } ?: expression
        }

        /** `(receiver?.range) ?: jump` as `(receiver ?: jump).range`. */
        private fun elvis(e: IrBlock): IrExpression? {
            val (tmp, test) = nullTest(e) ?: return null
            if (!test.branches[0].result.type.isNothing()) return null
            val value = test.branches[1].result
            if (value !is IrGetValue || value.symbol != tmp.symbol) return null
            val call = viewCall(tmp.initializer) ?: return null
            val read = receiverRead(call.selector, call.tmp.symbol) ?: return null
            val range = call.selector
            val nonNull = if (read is IrTypeOperatorCall) read.type else call.tmp.type.makeNotNull()
            tmp.initializer = call.tmp.initializer
            tmp.type = call.tmp.type
            test.branches[0].condition.transformChildrenVoid(Retype(tmp))
            test.branches[1].result = IrGetValueImpl(value.startOffset, value.endOffset, tmp.type, tmp.symbol, value.origin)
            test.type = nonNull
            e.type = nonNull
            return replaced(range, read, e)
        }

        /** `(receiver?.range)?.selector` as `receiver?.(range.selector)`; what the outer call is without a receiver is what the one call is. */
        private fun chained(e: IrBlock): IrExpression? {
            val (tmp, test) = nullTest(e) ?: return null
            val inner = viewCall(tmp.initializer) ?: return null
            val otherwise = test.branches[0].result
            if (reads(otherwise, tmp.symbol) != 0) return null
            val selector = test.branches[1].result
            val read = receiverRead(selector, tmp.symbol) ?: return null
            inner.selector = replaced(selector, read, inner.selector)
            inner.test.branches[0].result = otherwise
            inner.test.type = test.type
            inner.block.type = e.type
            inner.block.origin = e.origin
            return inner.block
        }

        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            val f = expression.symbol.owner
            val pkg = (f.parent as? IrPackageFragment)?.packageFqName?.asString()
            val name = f.name.asString()
            when {
                expression.arguments.size == 1 && pkg == "kotlin.io" && (name == "println" || name == "print") -> text(expression.arguments[0])?.let { expression.arguments[0] = it }
                expression.arguments.size == 2 && name == "plus" && (f.parent as? IrClass)?.kotlinFqName?.asString() == "kotlin.String" -> text(expression.arguments[1])?.let { expression.arguments[1] = it }
                expression.arguments.size == 1 && pkg == "kotlin" && name == "toString" -> text(expression.arguments[0])?.let { return it }
            }
            return expression
        }

        override fun visitStringConcatenation(expression: IrStringConcatenation): IrExpression {
            expression.transformChildrenVoid(this)
            for ((i, a) in expression.arguments.withIndex()) text(a)?.let { expression.arguments[i] = it }
            return expression
        }

        /** The text of [e] when it is `receiver?.range`: `if (receiver == null) "null" else range.toString()`; else null. */
        private fun text(e: IrExpression?): IrExpression? {
            val call = rangeCall(e) ?: return null
            val range = call.selector
            val toString = range.type.classOrNull?.owner?.functions?.firstOrNull { it.name.asString() == "toString" && it.parameters.size == 1 } ?: return null
            val nothing = call.test.branches[0].result
            call.test.branches[0].result = IrConstImpl.string(nothing.startOffset, nothing.endOffset, stringType, "null")
            call.selector = IrCallImpl(range.startOffset, range.endOffset, stringType, toString.symbol, 0, null, null).also { it.arguments[0] = range }
            call.test.type = stringType
            call.block.type = stringType
            return call.block
        }

        /** [e] as a safe call whose value is a range that is null only without a receiver. */
        private fun rangeCall(e: IrExpression?): SafeCall? =
            (e as? IrBlock)?.takeIf { it.type.fq() in RANGES }?.let(::safeCall)?.takeIf { it.selector.type.let { t -> t.fq() in RANGES && !t.isMarkedNullable() } }

        /** [rangeCall], or P-815: `receiver?.withIndex()`, a view that a loop walks without making it. */
        private fun viewCall(e: IrExpression?): SafeCall? =
            rangeCall(e) ?: (e as? IrBlock)?.takeIf { it.type.fq() == "kotlin.collections.Iterable" }?.let(::safeCall)?.takeIf { IterableSources.indexed(it.selector) != null }

        private fun safeCall(e: IrBlock): SafeCall? {
            if (e.origin != IrStatementOrigin.SAFE_CALL) return null
            val (tmp, test) = nullTest(e) ?: return null
            if ((test.branches[0].result as? IrConst)?.let { it.value == null } != true) return null
            return SafeCall(e, tmp, test)
        }

        /** `{ val tmp = x; if (tmp == null) a else b }`, the block of `?.` and `?:`. */
        private fun nullTest(e: IrBlock): Pair<IrVariable, IrWhen>? {
            if (e.statements.size != 2) return null
            val tmp = e.statements[0] as? IrVariable ?: return null
            val test = e.statements[1] as? IrWhen ?: return null
            if (tmp.isVar || tmp.initializer == null || test.branches.size != 2 || (test.branches[1].condition as? IrConst)?.value != true) return null
            val c = test.branches[0].condition as? IrCall ?: return null
            if (c.symbol.owner.name.asString() != "EQEQ" || c.arguments.size != 2) return null
            if ((c.arguments[0] as? IrGetValue)?.symbol != tmp.symbol || (c.arguments[1] as? IrConst)?.let { it.value == null } != true) return null
            return tmp to test
        }

        /** The read of [tmp] in [selector], with the implicit cast around it, when it is the only one and what the selector evaluates first (`tmp.f(..)`, `tmp.f(..).g(..)`); else null. */
        private fun receiverRead(selector: IrExpression, tmp: IrValueSymbol): IrExpression? {
            if (reads(selector, tmp) != 1) return null
            var x: IrExpression = selector
            while (true) {
                if (bareRead(x, tmp)) return x
                x = when (x) {
                    is IrCall -> x.arguments.firstOrNull() ?: return null
                    is IrTypeOperatorCall -> x.argument
                    else -> return null
                }
            }
        }

        private fun reads(e: IrExpression, tmp: IrValueSymbol): Int {
            var n = 0
            e.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == tmp) n++ }
            }, null)
            return n
        }

        private fun bareRead(e: IrExpression, tmp: IrValueSymbol): Boolean =
            e is IrGetValue && e.symbol == tmp || e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST && (e.argument as? IrGetValue)?.symbol == tmp

        /** [e] with [value] in the place of its part [read]. */
        private fun replaced(e: IrExpression, read: IrExpression, value: IrExpression): IrExpression {
            if (e === read) return value
            e.transformChildrenVoid(object : IrElementTransformerVoid() {
                override fun visitExpression(expression: IrExpression): IrExpression = if (expression === read) value else super.visitExpression(expression)
            })
            return e
        }
    }

    /** The reads of [tmp] after its type has changed. */
    private class Retype(private val tmp: IrVariable) : IrElementTransformerVoid() {
        override fun visitGetValue(expression: IrGetValue): IrExpression =
            if (expression.symbol == tmp.symbol) IrGetValueImpl(expression.startOffset, expression.endOffset, tmp.type, tmp.symbol, expression.origin) else expression
    }

    private companion object {
        val RANGES = setOf(
            "kotlin.ranges.IntRange", "kotlin.ranges.IntProgression", "kotlin.ranges.LongRange", "kotlin.ranges.LongProgression",
            "kotlin.ranges.CharRange", "kotlin.ranges.CharProgression", "kotlin.ranges.UIntRange", "kotlin.ranges.UIntProgression",
            "kotlin.ranges.ULongRange", "kotlin.ranges.ULongProgression",
        )
    }
}
