package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.impl.IrGetObjectValueImpl
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import java.util.Collections
import java.util.IdentityHashMap

/**
 * P-294 (Q698): a local of type `Unit` is no Go variable. `Unit` has one value, so the local holds nothing that a read could not write down itself, and Go
 * has no `Unit` type for it (D9: `struct{}` only where a value is required). It comes from an inlined body above all: `val result = tx.block()` of
 * `transaction` with `T = Unit`, or the result temporary that [ExpressionToStatementLowering] gives a `Unit`-typed `try` / `when` value; a user's
 * `val x = println()` is the same thing.
 *
 * - `val x: Unit = init`: the initializer is a statement where the declaration was (evaluation order and effects as before); one that has no effect
 *   (`Unit`, a read of a value, a constant) is dropped, and so is a declaration without one;
 * - a read of `x` is the value `Unit` (`struct{}{}` where Go needs a value);
 * - `x = v` is `v`, evaluated for its effect (dropped when it has none).
 *
 * Runs right after [ExpressionToStatementLowering]: every `Unit` temporary that pass makes is gone before IrToGo and [gokotlin.backend.codegen.TryShapes]
 * read the statements. Not touched: a `Unit?` local (a real value, `null` or `Unit`), a `lateinit var`, a `for` loop variable or iterator (printed by the
 * loop header).
 */
class UnitLocalsLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val locals: MutableSet<IrValueSymbol> = Collections.newSetFromMap(IdentityHashMap())
        module.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitVariable(declaration: IrVariable) {
                if (eligible(declaration)) locals += declaration.symbol
                super.visitVariable(declaration)
            }
        })
        if (locals.isEmpty()) return
        val unit = ctx.irBuiltIns
        // what a read or a store of such a local became (identity): dropped where it is a statement without an effect
        val made: MutableSet<IrStatement> = Collections.newSetFromMap(IdentityHashMap())
        module.transformChildrenVoid(object : IrElementTransformerVoid() {
            override fun visitGetValue(expression: IrGetValue): IrExpression =
                if (expression.symbol in locals) IrGetObjectValueImpl(expression.startOffset, expression.endOffset, unit.unitType, unit.unitClass).also { made += it } else expression

            override fun visitSetValue(expression: IrSetValue): IrExpression {
                expression.transformChildrenVoid(this)
                return if (expression.symbol in locals) expression.value.also { made += it } else expression
            }

            override fun visitBlockBody(body: IrBlockBody): IrBody {
                body.transformChildrenVoid(this)
                replace(body.statements, valueAtEnd = false)
                return body
            }

            override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
                expression.transformChildrenVoid(this)
                // the last statement of a block that has a value other than `Unit` is that value: it stays
                replace(expression.statements, valueAtEnd = !TypeMapper.isUnit(expression.type))
                return expression
            }

            /** The declarations of `Unit` locals in [st] replaced by their initializers, and the statements without an effect that this pass left behind dropped. */
            private fun replace(st: MutableList<IrStatement>, valueAtEnd: Boolean) {
                if (st.none { (it is IrVariable && it.symbol in locals) || it in made }) return
                val out = ArrayList<IrStatement>(st.size)
                for ((i, s) in st.withIndex()) {
                    when {
                        s is IrVariable && s.symbol in locals -> s.initializer?.takeUnless(::noEffect)?.let { out += it }
                        // the last statement of a block whose value is not `Unit` is that value; a block of type `Unit` needs none
                        s in made && noEffect(s as IrExpression) && !(i == st.size - 1 && valueAtEnd) -> {}
                        else -> out += s
                    }
                }
                st.clear()
                st.addAll(out)
            }
        })
    }

    private fun eligible(v: IrVariable): Boolean =
        TypeMapper.isUnit(v.type) && !v.isLateinit && v.origin != IrDeclarationOrigin.FOR_LOOP_VARIABLE && v.origin != IrDeclarationOrigin.FOR_LOOP_ITERATOR

    private fun isUnitValue(s: IrStatement): Boolean = s is IrGetObjectValue && TypeMapper.isUnit(s.type)

    /** An initializer that does nothing but give a value: dropped with the declaration. */
    private fun noEffect(e: IrExpression): Boolean = isUnitValue(e) || e is IrGetValue || e is IrConst
}
