package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.backend.common.collectTailRecursionCalls
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.expressions.impl.IrWhenImpl
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/** P-807: a call that Kotlin counts as a tail call of its `tailrec` function ([TailCallMarks]); kept by the copies that the inliner makes of a local function. */
internal var IrCall.isTailCall: Boolean? by irAttribute(copyByDefault = true)

/**
 * P-807: marks the tail calls of the `tailrec` functions, with the rule of Kotlin's own backends (`collectTailRecursionCalls`: a call in a `try` or in a lambda is none, and the
 * frontend has warned about it). Kotlin's `TailrecLowering` itself is not used: it makes a loop over copies of all parameters, twice. Here a marked call stays an ordinary call through
 * all passes, so that its arguments are ordered, converted and completed with defaults as those of any call, and no pass meets a parameter that changes; the code generator writes the
 * loop (`codegen.TailLoop`).
 *
 * It runs before the inliners, which would make tail calls of the calls in the lambdas of inline functions. `a && f(x)` and `a || f(x)` in tail position become the `if` that they are:
 * Go has no jump inside an expression.
 */
class TailCallMarks : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) file.transformChildrenVoid(object : IrElementTransformerVoid() {
            override fun visitSimpleFunction(declaration: IrSimpleFunction): IrStatement {
                if (declaration.isTailrec && declaration.body != null) {
                    val calls = collectTailRecursionCalls(declaration, { false }, { false }).ir
                    for (c in calls) c.isTailCall = true
                    if (calls.isNotEmpty()) declaration.transformChildrenVoid(LogicalTails)
                }
                return super.visitSimpleFunction(declaration)
            }
        })
    }

    private object LogicalTails : IrElementTransformerVoid() {
        override fun visitWhen(expression: IrWhen): IrExpression {
            expression.transformChildrenVoid(this)
            if ((expression.origin != IrStatementOrigin.ANDAND && expression.origin != IrStatementOrigin.OROR) || expression.branches.none { endsInTailCall(it.result) }) return expression
            return IrWhenImpl(expression.startOffset, expression.endOffset, expression.type, IrStatementOrigin.IF).also { it.branches += expression.branches }
        }
    }

    private companion object {
        fun endsInTailCall(e: IrElement?): Boolean = when (e) {
            is IrCall -> e.isTailCall == true
            is IrWhen -> e.branches.any { endsInTailCall(it.result) }
            is IrContainerExpression -> endsInTailCall(e.statements.lastOrNull())
            is IrTypeOperatorCall -> (e.operator == IrTypeOperator.IMPLICIT_CAST || e.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) && endsInTailCall(e.argument)
            else -> false
        }
    }
}
