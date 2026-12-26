package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-545: `x?.let { f() } ?: g()` whose value nobody uses, where `f()` is a `Unit`: the `Unit?` of the safe call has no Go form, and the statement is an `if`. The
 * right side becomes the null branch of the safe call, `if (x != null) f() else g()`. It runs before every inliner, while fir2ir's blocks are as written. A safe
 * call whose own result may be null (`?.let { it?.f() }`) is left alone.
 *
 * P-645 (GG-005): the same move for a value that is used, when the `Int?`, `Double?` or `String?` between the two would be a pointer in Go: `find(x)?.t ?: d` with a
 * non-null `t` is `if (s == null) d else s.t`. The receiver, the one test and the member run as before; the second test could not be true.
 */
class UnitElvisLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val rewriter = object : IrElementTransformerVoid() {
            override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
                expression.transformChildrenVoid(this)
                if (expression.operator != IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) return expression
                return rewrite(expression.argument) ?: expression
            }

            override fun visitBlockBody(body: IrBlockBody) = super.visitBlockBody(body).also { statements(body.statements, body.statements.size) }

            override fun visitBlock(expression: IrBlock): IrExpression {
                val block = super.visitBlock(expression) as IrBlock
                return value(block) ?: block
            }

            /** The safe call of [e] as the whole elvis, when its result is a value that Go holds behind a pointer (or an `rt.Opt`) only because it may be null. */
            private fun value(e: IrBlock): IrExpression? {
                if (e.origin != IrStatementOrigin.ELVIS || e.statements.size != 2 || e.type.isMarkedNullable()) return null
                val tmp = e.statements[0] as? IrVariable ?: return null
                val safe = tmp.initializer as? IrBlock ?: return null
                if (safe.origin != IrStatementOrigin.SAFE_CALL || !(TypeMapper.isBoxed(tmp.type) || TypeMapper.isOpt(tmp.type))) return null
                val test = safe.statements.lastOrNull() as? IrWhen ?: return null
                val elvis = e.statements[1] as? IrWhen ?: return null
                val fallback = elvis.branches.firstOrNull()?.result ?: return null
                if (elvis.branches.size != 2 || (elvis.branches[1].result as? IrGetValue)?.symbol != tmp.symbol) return null
                if (test.branches.size != 2 || (test.branches[0].result as? IrConst)?.value != null || test.branches[1].result.type != e.type) return null
                if (fallback.type != e.type && !fallback.type.isNothing()) return null
                // still a `SAFE_CALL`: [InlinedConstantConditions] drops the receiver that a `null` argument of an inline function leaves unread
                return whole(safe, test, fallback, e.type)
            }

            private fun whole(safe: IrBlock, test: IrWhen, fallback: IrExpression, type: IrType): IrExpression {
                test.branches[0].result = fallback
                test.type = type
                test.origin = null
                safe.type = type
                return safe
            }

            override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
                expression.transformChildrenVoid(this)
                // the last one is the block's value, unused when the block is a `Unit`
                statements(expression.statements, expression.statements.size - if (expression.type.isUnit()) 0 else 1)
                return expression
            }

            override fun visitWhen(expression: IrWhen): IrExpression {
                expression.transformChildrenVoid(this)
                if (expression.type.isUnit()) for (b in expression.branches) rewrite(b.result)?.let { b.result = it }
                return expression
            }

            private fun statements(list: MutableList<IrStatement>, end: Int) {
                for (i in 0 until end) (list[i] as? IrExpression)?.let { e -> rewrite(e)?.let { list[i] = it } }
            }

            private fun rewrite(e: IrExpression): IrExpression? {
                val elvis = (e as? IrBlock)?.takeIf { it.origin == IrStatementOrigin.ELVIS && it.statements.size == 2 } ?: return null
                val safe = (elvis.statements[0] as? IrVariable)?.initializer as? IrBlock ?: return null
                if (safe.origin != IrStatementOrigin.SAFE_CALL) return null
                val test = safe.statements.lastOrNull() as? IrWhen ?: return null
                val fallback = (elvis.statements[1] as? IrWhen)?.branches?.firstOrNull()?.result ?: return null
                if (test.branches.size != 2 || (test.branches[0].result as? IrConst)?.value != null || !test.branches[1].result.type.isUnit()) return null
                if (!fallback.type.isUnit() && !fallback.type.isNothing()) return null
                return whole(safe, test, fallback, ctx.irBuiltIns.unitType).also { safe.origin = null }
            }
        }
        for (file in module.files) file.transformChildrenVoid(rewriter)
    }
}
