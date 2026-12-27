package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isPrimitiveType
import org.jetbrains.kotlin.ir.types.isString
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-695: `a() && b()` and `a() || b()` whose value nobody reads are `if a() { b() }` and `if !a() { b() }` (Go has no expression statement of a `&&`). An operand whose
 * evaluation does nothing leaves no code. Runs right before the expression lowering, which then treats them as any `if` without a value. An operand of type `Nothing`
 * (`ok || return`) is left to that lowering, which already does it (P-496).
 */
class LogicalStatements : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val dropped = DroppedLogical(ctx.irBuiltIns)
        for (file in module.files) file.transformChildrenVoid(object : IrElementTransformerVoid() {
            override fun visitBlockBody(body: IrBlockBody): IrBody {
                body.transformChildrenVoid(this)
                dropped.statements(body.statements, body.statements.size)
                return body
            }

            override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
                expression.transformChildrenVoid(this)
                // the last statement is the value of the block, unless the block has none
                dropped.statements(expression.statements, if (expression.type.isUnit()) expression.statements.size else expression.statements.size - 1)
                return expression
            }

            override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
                expression.transformChildrenVoid(this)
                if (expression.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) dropped.drop(expression.argument)?.let { expression.argument = it }
                return expression
            }
        })
    }
}

private class DroppedLogical(private val builtIns: IrBuiltIns) {
    fun statements(list: MutableList<IrStatement>, count: Int) {
        for (i in 0 until count) (list[i] as? IrExpression)?.let(::drop)?.let { list[i] = it }
    }

    /** What takes the place of [e], whose value nobody reads; null when there is no `&&` / `||` to replace. Blocks, `if`s and `try`s are changed in place. */
    fun drop(e: IrExpression): IrExpression? = when (e) {
        is IrWhen -> if (isLogical(e)) statement(e) else {
            var changed = false
            for (b in e.branches) drop(b.result)?.let { b.result = it; changed = true }
            if (changed) e.type = builtIns.unitType
            e.takeIf { changed }
        }
        is IrContainerExpression -> (e.statements.lastOrNull() as? IrExpression)?.let(::drop)?.let { e.statements[e.statements.lastIndex] = it; e.type = builtIns.unitType; e }
        is IrTry -> {
            var changed = false
            drop(e.tryResult)?.let { e.tryResult = it; changed = true }
            for (c in e.catches) drop(c.result)?.let { c.result = it; changed = true }
            if (changed) e.type = builtIns.unitType
            e.takeIf { changed }
        }
        else -> null
    }

    private fun isLogical(w: IrWhen) = (w.origin == IrStatementOrigin.ANDAND || w.origin == IrStatementOrigin.OROR) && w.branches.size == 2

    private fun statement(w: IrWhen): IrExpression? {
        val andand = w.origin == IrStatementOrigin.ANDAND
        val a = w.branches[0].condition
        val b = if (andand) w.branches[0].result else w.branches[1].result
        if (a.type.isNothing() || b.type.isNothing()) return null
        val then = discarded(b) ?: return discarded(a) ?: IrBlockImpl(w.startOffset, w.endOffset, builtIns.unitType)
        val result = IrWhenImpl(w.startOffset, w.endOffset, builtIns.unitType, IrStatementOrigin.IF)
        result.branches += IrBranchImpl(a.startOffset, b.endOffset, if (andand) a else not(a), then)
        return result
    }

    /** The statement that evaluates [e] and drops its value; null when the evaluation does nothing. */
    private fun discarded(e: IrExpression): IrExpression? = when {
        doesNothing(e) -> null
        e is IrWhen && isLogical(e) -> statement(e) ?: coerced(e)
        else -> drop(e) ?: coerced(e)
    }

    private fun coerced(e: IrExpression): IrExpression = IrTypeOperatorCallImpl(e.startOffset, e.endOffset, builtIns.unitType, IrTypeOperator.IMPLICIT_COERCION_TO_UNIT, builtIns.unitType, e)

    /** A constant, a read, a type test or comparison of those: neither runs code nor can fail. */
    private fun doesNothing(e: IrExpression): Boolean = when (e) {
        is IrConst -> true
        is IrGetValue -> isPlainRead(e)
        is IrTypeOperatorCall -> (e.operator == IrTypeOperator.INSTANCEOF || e.operator == IrTypeOperator.NOT_INSTANCEOF || e.operator == IrTypeOperator.IMPLICIT_CAST) && doesNothing(e.argument)
        is IrWhen -> isLogical(e) && e.branches.all { doesNothing(it.condition) && doesNothing(it.result) }
        is IrGetField -> e.receiver?.let(::doesNothing) != false
        is IrCall -> (comparison(e) || storedProperty(e)) && e.arguments.all { it != null && doesNothing(it) }
        else -> false
    }

    /** The read of a property that is a field or a variable in Go: its getter is the default one and nothing overrides it, and it is no `lateinit` one, whose read throws. */
    private fun storedProperty(c: IrCall): Boolean {
        val f = c.symbol.owner
        val property = f.correspondingPropertySymbol?.owner ?: return false
        return property.getter === f && f.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && f.modality == Modality.FINAL && property.backingField != null && !property.isLateinit && !property.isDelegated
    }

    /** `!`, a comparison of numbers, or `==` of primitives, strings and `null` (another `==` calls `equals`). */
    private fun comparison(c: IrCall): Boolean {
        val f = c.symbol
        if (f == builtIns.booleanNotSymbol) return true
        if (f == builtIns.eqeqSymbol || f == builtIns.eqeqeqSymbol) return c.arguments.any { (it as? IrConst)?.value == null && it is IrConst } || c.arguments.all { it != null && (it.type.isPrimitiveType() || it.type.isString()) }
        return Builtins.classify(f.owner, c.arguments.size) is CalleeKind.Operator && c.origin.let { it == IrStatementOrigin.LT || it == IrStatementOrigin.GT || it == IrStatementOrigin.LTEQ || it == IrStatementOrigin.GTEQ }
    }

    /** `!e`, and `e` for `!!e`. */
    private fun not(e: IrExpression): IrExpression {
        if (e is IrCall && e.symbol == builtIns.booleanNotSymbol) return e.arguments[0]!!
        val call = IrCallImpl(e.startOffset, e.endOffset, builtIns.booleanType, builtIns.booleanNotSymbol, 0, IrStatementOrigin.EXCL, null)
        call.arguments[0] = e
        return call
    }
}
