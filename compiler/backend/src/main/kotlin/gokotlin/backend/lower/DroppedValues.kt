package gokotlin.backend.lower

import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.IrGetObjectValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.types.isBoolean
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid

/**
 * P-647: follows a value that nothing uses to the calls that give it: through blocks, inlined functions (their `return`s), `if` / `when`, `try` and casts. [leaf] makes a
 * call that needs no value of such a call, or null to leave it. Where one was replaced, what is around it has no value either: it becomes `Unit`.
 */
class DroppedValues(private val irBuiltIns: IrBuiltIns, private val leaf: (IrCall) -> IrExpression?) {
    /** [e], whose value nothing uses: what takes its place, null when there is no call to replace (nothing is changed then). */
    fun drop(e: IrExpression): IrExpression? = when (e) {
        // `!ch.trySend(v)` as a statement: the negation of nothing is nothing
        is IrCall -> leaf(e) ?: e.dispatchReceiver?.takeIf { e.symbol.owner.name.asString() == "not" && it.type.isBoolean() }?.let { drop(it) }
        is IrTypeOperatorCall ->
            if (e.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT || e.operator == IrTypeOperator.IMPLICIT_CAST) drop(e.argument) else null
        is IrReturnableBlock -> returnable(e)
        is IrContainerExpression -> if (last(e)) e.also { it.type = irBuiltIns.unitType } else null
        is IrWhen -> {
            var changed = false
            for (b in e.branches) drop(b.result)?.let { b.result = it; changed = true }
            if (!changed) null else {
                for (b in e.branches) b.result = unit(b.result)
                e.also { it.type = irBuiltIns.unitType }
            }
        }
        is IrTry -> {
            var changed = false
            drop(e.tryResult)?.let { e.tryResult = it; changed = true }
            for (c in e.catches) drop(c.result)?.let { c.result = it; changed = true }
            if (!changed) null else {
                e.tryResult = unit(e.tryResult)
                for (c in e.catches) c.result = unit(c.result)
                e.also { it.type = irBuiltIns.unitType }
            }
        }
        else -> null
    }

    /** True when the last statement of [e], its value, was replaced. */
    private fun last(e: IrContainerExpression): Boolean {
        val s = e.statements.lastOrNull() as? IrExpression ?: return false
        e.statements[e.statements.lastIndex] = drop(s) ?: return false
        return true
    }

    private fun returnable(block: IrReturnableBlock): IrExpression? {
        val returns = ArrayList<IrReturn>()
        block.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitReturn(expression: IrReturn) {
                super.visitReturn(expression)
                if (expression.returnTargetSymbol == block.symbol) returns += expression
            }
        })
        var changed = last(block)
        for (r in returns) drop(r.value)?.let { r.value = it; changed = true }
        if (!changed) return null
        for (r in returns) r.value = unit(r.value)
        block.type = irBuiltIns.unitType
        return block
    }

    /** [v] as a value of a `Unit` place: a constant or a read is nothing, anything else keeps what it does. */
    private fun unit(v: IrExpression): IrExpression = when {
        v.type.isUnit() || v.type.isNothing() -> v
        v is IrConst || v is IrGetValue -> IrGetObjectValueImpl(v.startOffset, v.endOffset, irBuiltIns.unitType, irBuiltIns.unitClass)
        else -> IrTypeOperatorCallImpl(v.startOffset, v.endOffset, irBuiltIns.unitType, IrTypeOperator.IMPLICIT_COERCION_TO_UNIT, irBuiltIns.unitType, v)
    }
}
