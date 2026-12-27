package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-488 (Q1230): a temporary of the compiler that nothing reads is no variable in Go ("declared and not used"). Its reads go away with the code that the passes before
 * drop: a branch that a constant decides, what follows a `return`. So this runs after the last of them. What the initializer does is a statement in its place (a call, and
 * a value that may fail: `f(xs[9])` of an inline `f` that ignores its argument still fails), a constant, a read, a lambda or a list of them is nothing.
 */
class UnreadTemporaries : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        dropUnread(module)
    }

    /** Drops the temporaries in [root] that nothing in [root] reads, where [root] holds every read of them; true when there was one. */
    fun dropUnread(root: IrElement): Boolean {
        var dropped = false
        val used = HashSet<IrValueSymbol>() // lookups only
        root.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitGetValue(expression: IrGetValue) { used += expression.symbol }
            override fun visitSetValue(expression: IrSetValue) {
                used += expression.symbol
                super.visitSetValue(expression)
            }
        })
        root.transform(object : IrElementTransformerVoid() {
            override fun visitBlockBody(body: IrBlockBody): IrBody {
                body.transformChildrenVoid(this)
                drop(body.statements)
                return body
            }

            override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
                expression.transformChildrenVoid(this)
                drop(expression.statements)
                return expression
            }

            private fun drop(statements: MutableList<IrStatement>) {
                var i = 0
                while (i < statements.size) {
                    val v = statements[i] as? IrVariable
                    if (v == null || v.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE || v.symbol in used) { i++; continue }
                    val init = v.initializer
                    dropped = true
                    if (init == null || isPure(init)) statements.removeAt(i) else statements[i++] = init
                }
            }

            private fun isPure(e: IrExpression): Boolean = when (e) {
                is IrConst, is IrGetEnumValue, is IrFunctionExpression -> true
                is IrGetValue -> isPlainRead(e)
                is IrVararg -> e.elements.all { it is IrExpression && isPure(it) }
                is IrContainerExpression -> e !is IrReturnableBlock && (e.statements.singleOrNull() as? IrExpression)?.let(::isPure) == true
                is IrTypeOperatorCall -> e.operator == IrTypeOperator.IMPLICIT_CAST && isPure(e.argument)
                else -> false
            }
        }, null)
        return dropped
    }
}
