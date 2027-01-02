package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.HeaderDeclarations
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.types.isAny
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-675 (Q1424): a companion that is a value of its interfaces (P-21) is the package variable `HCompanion`, so a read of it runs nothing by itself. Where Kotlin's read
 * starts the class, `take(H)` becomes the block `{ H; H }`: `hClassInit.Run(initHCompanion)` in front of the statement, then the variable. No block for a companion with
 * nothing to run, for the receiver of a member the companion declares itself (the Go function starts it), inside the companion, or after a trigger that already
 * stands there ([startedBefore]). Runs last before [ExpressionToStatementLowering], which orders the operands around the statement.
 */
class CompanionValueLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val rewriter = Rewriter()
        for (file in module.files) file.transformChildrenVoid(rewriter)
    }

    private class Rewriter : IrElementTransformerVoid() {
        private val runs = HashMap<IrClass, Boolean>() // lookups only
        private val inside = ArrayList<IrClass>()

        private fun starts(c: IrClass): Boolean = runs.getOrPut(c) {
            c.isCompanion && c.superTypes.any { !it.isAny() } && !isInertObject(c) && (HeaderDeclarations.inHeader(c) || companionRunsAtFirstUse(c))
        }

        override fun visitClass(declaration: IrClass): IrStatement {
            inside += declaration
            try {
                return super.visitClass(declaration)
            } finally {
                inside.removeAt(inside.lastIndex)
            }
        }

        override fun visitGetObjectValue(expression: IrGetObjectValue): IrExpression {
            val c = expression.symbol.owner
            if (expression.startedBefore == true || c in inside || !starts(c)) return expression
            val s = expression.startOffset; val e = expression.endOffset
            val first = org.jetbrains.kotlin.ir.expressions.impl.IrGetObjectValueImpl(s, e, expression.type, expression.symbol)
            expression.startedBefore = true
            return IrBlockImpl(s, e, expression.type, null, listOf(first, expression))
        }

        /** [e] is read for something else than its value: a statement, or the receiver of what the companion declares itself. */
        private fun keep(e: IrExpression?): Boolean {
            var x = e
            while (x is IrTypeOperatorCall && x.operator == IrTypeOperator.IMPLICIT_CAST) x = x.argument
            return x is IrGetObjectValue
        }

        override fun visitCall(expression: IrCall): IrExpression {
            val f = expression.symbol.owner
            val owner = f.parent as? IrClass
            val receiver = expression.dispatchReceiver
            if (owner == null || !owner.isCompanion || f.isFakeOverride || !keep(receiver)) return super.visitCall(expression)
            for (i in expression.arguments.indices) if (expression.arguments[i] !== receiver) expression.arguments[i] = expression.arguments[i]?.transform(this, null)
            return expression
        }

        override fun visitGetField(expression: IrGetField): IrExpression = if (keep(expression.receiver)) expression else super.visitGetField(expression)

        override fun visitSetField(expression: IrSetField): IrExpression {
            if (!keep(expression.receiver)) return super.visitSetField(expression)
            expression.value = expression.value.transform(this, null)
            return expression
        }

        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            val value = if (expression.type.isUnit()) -1 else expression.statements.lastIndex
            for (i in expression.statements.indices) statement(expression.statements, i, i != value)
            return expression
        }

        override fun visitBlockBody(body: IrBlockBody): org.jetbrains.kotlin.ir.expressions.IrBody {
            for (i in body.statements.indices) statement(body.statements, i, true)
            return body
        }

        override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression =
            if (expression.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT && keep(expression.argument)) expression else super.visitTypeOperator(expression)

        /** `objectStatement` of IrToGo makes the trigger of an object that stands as a statement. */
        private fun statement(statements: MutableList<IrStatement>, i: Int, discarded: Boolean) {
            val s = statements[i]
            if (discarded && s is IrGetObjectValue) return
            statements[i] = s.transform(this, null) as IrStatement
        }
    }
}
