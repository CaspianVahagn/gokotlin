package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetObjectValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid

/**
 * P-887: for `E.g(b = f(), a = h())`, whose arguments are evaluated in another order than that of the parameters, fir2ir keeps the receiver in a temporary too, `{ val this = E; val b = f(); val a = h();
 * this.g(a, b) }`. The companion of a class is no value in Go, and its members are functions of the package, so the call names `E` again and the class starts where the temporary stood: the statement `E`
 * ([gokotlin.backend.codegen.ClassCodegen.objectStatement]: nothing for a companion that is initialised with the program). In the class itself and its subclasses it has started.
 *
 * Runs before [EntryStarts], which puts the start of an enum class in front of the whole statement where it may.
 */
class CompanionReceivers : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) file.transformChildren(Rewriter(), null)
    }

    private class Rewriter : IrElementTransformerVoid() {
        private var inside: IrClass? = null

        override fun visitClass(declaration: IrClass): IrStatement {
            val outer = inside
            inside = declaration
            try { return super.visitClass(declaration) } finally { inside = outer }
        }

        override fun visitBlock(expression: IrBlock): IrExpression {
            expression.transformChildren(this, null)
            if (expression.origin != IrStatementOrigin.ARGUMENTS_REORDERING_FOR_CALL) return expression
            val receiver = expression.statements.firstOrNull() as? IrVariable ?: return expression
            val value = receiver.initializer
            val comp = when (value) {
                is IrGetObjectValue -> value.symbol.owner
                is IrGetValue -> inside?.takeIf { it.thisReceiver?.symbol == value.symbol || isThisOf(it, value) } // a call in the companion itself
                else -> null
            }?.takeIf { c -> c.isCompanion && !inLibraryPackage(c) && (c.parent as? IrClass)?.let { !GoStub.isStubClass(it) } == true } ?: return expression
            val rest = expression.statements.drop(1)
            for (s in rest) s.transform(object : IrElementTransformerVoid() {
                override fun visitGetValue(expression: IrGetValue): IrExpression = when {
                    expression.symbol != receiver.symbol -> expression
                    value is IrGetValue -> IrGetValueImpl(expression.startOffset, expression.endOffset, value.type, value.symbol, null)
                    else -> IrGetObjectValueImpl(expression.startOffset, expression.endOffset, value!!.type, comp.symbol).also { it.startedBefore = true }
                }
            }, null)
            val start = value.takeIf { it is IrGetObjectValue && !isStarted(comp, inside) }
            return IrBlockImpl(expression.startOffset, expression.endOffset, expression.type, null, listOfNotNull(start) + rest)
        }

        /** [v] is the receiver of a member of [c]. */
        private fun isThisOf(c: IrClass, v: IrGetValue): Boolean = v.symbol.owner.let { p ->
            p is IrValueParameter && p.kind == IrParameterKind.DispatchReceiver && (p.parent as? IrFunction)?.parent === c
        }
    }
}
