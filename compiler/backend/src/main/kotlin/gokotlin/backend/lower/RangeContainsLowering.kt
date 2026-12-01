package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * `x in a..b`, `x in a until b`, `x in a..<b` and their negations become comparisons (S1-03, shared with `when` branches and
 * every other use of `in`; spec 03-core-language.md#when-s1-03):
 *
 *     x in a..b    ->  x >= a && x <= b          x !in a..b   ->  x < a || x > b
 *     x in a until b  ->  x >= a && x < b        x !in a until b -> x < a || x >= b
 *
 * No `IntRange` object is created. The operands are evaluated once and in Kotlin's order (`a`, `b`, then `x`): when one of them
 * could be affected by another (calls) the non-trivial ones go through temporaries first, as a value block that the
 * expression lowering hoists. Ranges that are not written inline (`x in r`, `x in 10 downTo 0`) are left alone and reported
 * as unsupported by IrToGo.
 */
class RangeContainsLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val rewriter = Rewriter(IrKit(ctx))
        for (file in module.files) file.transformChildrenVoid(rewriter)
    }

    private class Rewriter(private val kit: IrKit) : IrElementTransformerVoid() {
        private var fn: IrFunction? = null

        override fun visitSimpleFunction(declaration: IrSimpleFunction): IrStatement {
            val saved = fn
            fn = declaration
            try { return super.visitSimpleFunction(declaration) } finally { fn = saved }
        }

        override fun visitCall(expression: IrCall): IrExpression {
            val negated = expression.origin == IrStatementOrigin.NOT_IN && expression.symbol.owner.name.asString() == "not"
            val contains = if (negated) expression.arguments.getOrNull(0) as? IrCall else expression
            if (contains != null && contains.symbol.owner.name.asString() == "contains" && (contains.origin == IrStatementOrigin.IN || contains.origin == IrStatementOrigin.NOT_IN)) {
                rewrite(contains, negated)?.let { return it }
            }
            return super.visitCall(expression)
        }

        private fun rewrite(contains: IrCall, negated: Boolean): IrExpression? {
            val owner = fn ?: return null
            val range = simpleRange(contains.arguments.getOrNull(0) ?: return null) ?: return null
            val xArg = contains.arguments.getOrNull(1) ?: return null
            if (range.first.type.fq() != xArg.type.fq() || range.last.type.fq() != xArg.type.fq()) return null
            val a0 = range.first.transform(this, null)
            val b0 = range.last.transform(this, null)
            val x0 = xArg.transform(this, null)

            val impure = !(kit.isPure(a0) && kit.isPure(b0) && kit.isPure(x0))
            val temps = ArrayList<IrStatement>()
            fun operand(e: IrExpression, plainOnly: Boolean): IrExpression {
                val plain = e is IrConst || e is IrGetValue
                val spill = (impure && !kit.isStable(e)) || (plainOnly && !plain)
                if (!spill) return e
                val t = kit.temp(owner, e)
                temps += t
                return kit.read(t, e)
            }
            val a = operand(a0, plainOnly = false)
            val b = operand(b0, plainOnly = false)
            val x = operand(x0, plainOnly = true)

            val cond = if (!negated) {
                val lo = kit.cmp(Cmp.GE, x, a, contains) ?: return null
                val hi = kit.cmp(if (range.exclusive) Cmp.LT else Cmp.LE, copy(x), b, contains) ?: return null
                kit.and(lo, hi, contains)
            } else {
                val lo = kit.cmp(Cmp.LT, x, a, contains) ?: return null
                val hi = kit.cmp(if (range.exclusive) Cmp.GE else Cmp.GT, copy(x), b, contains) ?: return null
                kit.or(lo, hi, contains)
            }
            if (temps.isEmpty()) return cond
            return IrBlockImpl(contains.startOffset, contains.endOffset, cond.type, null, temps + cond)
        }

        /** A second occurrence of a constant or a plain read. */
        private fun copy(e: IrExpression): IrExpression = when (e) {
            is IrConst -> IrConstImpl(e.startOffset, e.endOffset, e.type, e.kind, e.value)
            is IrGetValue -> IrGetValueImpl(e.startOffset, e.endOffset, e.type, e.symbol, null)
            else -> error("only constants and reads are duplicated: $e")
        }
    }
}
