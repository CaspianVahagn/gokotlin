package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.IrComposite
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetObjectValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid

/**
 * P-887: fir2ir keeps the receiver of a call in a temporary when it is evaluated before something else or read twice: `{ val this = E; val b = f(); val a = h(); this.g(a, b) }` for the named arguments of
 * `E.g(b = f(), a = h())`, `{ val array = E; val index = f(); array.set(index, array.get(index) + 1) }` for `E[f()] += 1` (the same for `++` and `--`), `{ val receiver = E; if (receiver == null) null else
 * receiver.g() }` for `E?.g()`, and `val (a, b) = E`. The companion of a class is no value in Go, and its members are functions of the package, so the call names `E` again and the class starts where the temporary stood: the
 * statement `E` ([gokotlin.backend.codegen.ClassCodegen.objectStatement]: nothing for a companion that is initialised with the program). In the class itself and its subclasses it has started.
 *
 * Runs before [EntryStarts], which puts the start of an enum class in front of the whole statement where it may, and before the inliner, so that every temporary is one of fir2ir.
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
            if (!nameCompanions(expression.statements)) return expression
            // a companion is not null: of `E?.g()` the call is left, with its own type
            val called = if (expression.origin == IrStatementOrigin.SAFE_CALL) (expression.statements.last() as? IrWhen)?.branches?.last()?.result else null
            if (called == null) return IrBlockImpl(expression.startOffset, expression.endOffset, expression.type, null, expression.statements)
            val start = expression.statements.dropLast(1)
            return if (start.isEmpty()) called else IrBlockImpl(expression.startOffset, expression.endOffset, called.type, null, start + called)
        }

        override fun visitComposite(expression: IrComposite): IrExpression {
            expression.transformChildren(this, null)
            nameCompanions(expression.statements)
            return expression
        }

        override fun visitBlockBody(body: IrBlockBody): IrBody {
            body.transformChildren(this, null)
            nameCompanions(body.statements)
            return body
        }

        /** Of each temporary among [statements] that holds a companion, the start of the class is left where it has to run; the statements behind it name the companion. False when there is none. */
        private fun nameCompanions(statements: MutableList<IrStatement>): Boolean {
            var found = false
            var i = 0
            while (i < statements.size) {
                val receiver = statements[i++] as? IrVariable ?: continue
                if (receiver.isVar || receiver.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) continue
                val value = receiver.initializer
                val comp = when (value) {
                    is IrGetObjectValue -> value.symbol.owner
                    is IrGetValue -> inside?.takeIf { it.thisReceiver?.symbol == value.symbol || isThisOf(it, value) } // a call in the companion itself
                    else -> null
                }?.takeIf { c -> c.isCompanion && !inLibraryPackage(c) && (c.parent as? IrClass)?.let { !GoStub.isStubClass(it) } == true } ?: continue
                found = true
                val named = object : IrElementTransformerVoid() {
                    override fun visitGetValue(expression: IrGetValue): IrExpression = when {
                        expression.symbol != receiver.symbol -> expression
                        value is IrGetValue -> IrGetValueImpl(expression.startOffset, expression.endOffset, value.type, value.symbol, null)
                        else -> IrGetObjectValueImpl(expression.startOffset, expression.endOffset, value!!.type, comp.symbol).also { it.startedBefore = true }
                    }
                }
                if (value is IrGetObjectValue && !isStarted(comp, inside)) statements[i - 1] = value else statements.removeAt(--i)
                for (k in i until statements.size) statements[k] = statements[k].transform(named, null) as IrStatement
            }
            return found
        }

        /** [v] is the receiver of a member of [c]. */
        private fun isThisOf(c: IrClass, v: IrGetValue): Boolean = v.symbol.owner.let { p ->
            p is IrValueParameter && p.kind == IrParameterKind.DispatchReceiver && (p.parent as? IrFunction)?.parent === c
        }
    }
}
