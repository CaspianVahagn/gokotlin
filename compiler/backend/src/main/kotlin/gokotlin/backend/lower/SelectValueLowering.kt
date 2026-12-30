package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetObjectValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrReturnImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrSetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.Name

/**
 * P-541: a `select` whose value is used. A Go `select` is a statement, so the values of the case lambdas (each `return` of a lambda, its last expression included)
 * go where the value of the `select` goes:
 *
 *     return select { ... v ... }      ->  select { ... return v ... }
 *     val x = select { ... v ... }     ->  var x T; select { ... x = v ... }
 *     f(select { ... v ... })          ->  { var _t T; select { ... _t = v ... }; _t }
 *
 * and where nothing uses it they are statements. `return@case` still ends the case. A `select` of `Unit` or of `Nothing` (every case returns or throws) is the
 * statement it was. It runs after the inliner (`trySend` / `tryReceive` are such selects) and before the expression lowering, which gives each `v` its statements.
 */
class SelectValueLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) file.transformChildrenVoid(Rewriter(ctx))
    }

    private class Rewriter(private val ctx: GoktContext) : IrElementTransformerVoid() {
        private val unit get() = ctx.irBuiltIns.unitType
        private var parent: IrDeclarationParent? = null

        /** The initializer of a property: a temporary of it belongs to what declares the property. */
        override fun visitField(declaration: IrField): IrStatement {
            val outer = parent
            parent = declaration.parent
            try { return super.visitField(declaration) } finally { parent = outer }
        }

        override fun visitFunction(declaration: IrFunction): IrStatement {
            val outer = parent
            parent = declaration
            try { return super.visitFunction(declaration) } finally { parent = outer }
        }

        /** [e] when it is a `select` with a value. One whose cases all return or throw has none, whatever type it is given: it becomes a `Nothing` statement here. */
        private fun valued(e: IrExpression?): IrCall? {
            val c = (e as? IrCall)?.takeIf { SelectCalls.isSelect(it) && !it.type.isUnit() && !it.type.isNothing() && block(it) != null } ?: return null
            if (gives(c)) return c
            c.transformChildrenVoid(this)
            statement(c) { null }
            c.type = ctx.irBuiltIns.nothingType
            return null
        }

        private fun cases(c: IrCall): List<IrSimpleFunction> {
            val select = block(c)!!
            val scope = select.parameters.firstOrNull()?.symbol
            return (select.body as? IrBlockBody)?.statements.orEmpty().mapNotNull { (SelectCalls.caseCall(it, scope)?.arguments?.lastOrNull() as? IrFunctionExpression)?.function }
        }

        /** True when a case of [c] can end with a value. */
        private fun gives(c: IrCall): Boolean = cases(c).any { case ->
            var found = false
            case.body?.acceptVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
                override fun visitReturn(expression: IrReturn) {
                    if (expression.returnTargetSymbol == case.symbol && !cannotComplete(expression.value)) found = true else super.visitReturn(expression)
                }
            })
            found
        }

        private fun block(c: IrCall): IrSimpleFunction? = (c.arguments.singleOrNull() as? IrFunctionExpression)?.function

        /** True when a case of [c] declares [name]: a value stored there would go to that one, so it takes a temporary. */
        private fun declares(c: IrCall, name: Name): Boolean {
            var found = false
            block(c)!!.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
                override fun visitVariable(declaration: IrVariable) { if (declaration.name == name) found = true; super.visitVariable(declaration) }
                override fun visitValueParameter(declaration: IrValueParameter) { if (declaration.name == name) found = true }
            }, null)
            return found
        }

        /** Turns [c] into a statement whose case lambdas give their values to [use]. */
        private fun statement(c: IrCall, use: (IrExpression) -> IrStatement?) {
            for (case in cases(c)) give(case, use)
            c.type = unit
            c.typeArguments[0] = unit
        }

        /** Every `return v` of the case lambda [case] becomes what [use] makes of `v`, followed by the plain `return` that ends the case. */
        private fun give(case: IrSimpleFunction, use: (IrExpression) -> IrStatement?) {
            val body = case.body as? IrBlockBody ?: return
            case.returnType = unit
            fun unitValue(at: IrElement) = IrGetObjectValueImpl(at.startOffset, at.endOffset, unit, ctx.irBuiltIns.unitClass)
            body.transformChildrenVoid(object : IrElementTransformerVoid() {
                override fun visitReturn(expression: IrReturn): IrExpression {
                    expression.transformChildrenVoid(this)
                    if (expression.returnTargetSymbol != case.symbol) return expression
                    val v = expression.value
                    if (cannotComplete(v)) return v // P-836: also `if (done) break else continue`, whose type is that of the `select`
                    expression.value = unitValue(expression)
                    val given = use(v) ?: return expression
                    // the `return` of the enclosing function ends the case itself
                    if (given is IrReturn) return given
                    return IrBlockImpl(v.startOffset, v.endOffset, ctx.irBuiltIns.nothingType, null, listOf(given, expression))
                }
            })
            // the trailing `{ given; return }` as statements of the lambda's body, where IrToGo drops the last `return`
            val last = body.statements.lastOrNull() as? IrBlockImpl
            if (last != null && last.origin == null && (last.statements.lastOrNull() as? IrReturn)?.returnTargetSymbol == case.symbol) {
                body.statements.removeAt(body.statements.lastIndex)
                body.statements.addAll(last.statements)
            }
        }

        /** A value that nothing uses: nothing for a read (Go rejects a variable that only such a read uses), else a statement. */
        private fun discard(v: IrExpression): IrStatement? =
            if (isPlainRead(v) || v is IrConst) null else if (v.type.isUnit()) v else IrTypeOperatorCallImpl(v.startOffset, v.endOffset, unit, IrTypeOperator.IMPLICIT_COERCION_TO_UNIT, unit, v)

        private fun store(v: IrVariable): (IrExpression) -> IrStatement =
            { value -> IrSetValueImpl(value.startOffset, value.endOffset, unit, v.symbol, value, null) }

        private fun variable(at: IrElement, type: IrType): IrVariable = buildVariable(
            parent, at.startOffset, at.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("_t"), type, isVar = true,
        )

        override fun visitReturn(expression: IrReturn): IrExpression {
            val target = expression.returnTargetSymbol
            val c = valued(expression.value)?.takeIf { target.owner is IrSimpleFunction } ?: return super.visitReturn(expression)
            c.transformChildrenVoid(this)
            statement(c) { v -> IrReturnImpl(v.startOffset, v.endOffset, ctx.irBuiltIns.nothingType, target, v) }
            // the cases return: nothing is behind the `select`
            c.type = ctx.irBuiltIns.nothingType
            return c
        }

        /** P-647: the `select`s that give a value which nothing uses, also through an inlined `trySend`, an `if` or a `try`. */
        private val dropped = DroppedValues(ctx.irBuiltIns) { call ->
            valued(call)?.also { c ->
                c.transformChildrenVoid(this)
                statement(c, ::discard)
            }
        }

        override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
            if (expression.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) dropped.drop(expression.argument)?.let { return it.transform(this, null) }
            return super.visitTypeOperator(expression)
        }

        override fun visitBlockBody(body: IrBlockBody): org.jetbrains.kotlin.ir.expressions.IrBody {
            list(body.statements, body.statements.size)
            return body
        }

        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            // [list] transforms the last statement, the value, too. P-829: once more here doubled the work for every block around an expression
            list(expression.statements, expression.statements.size - if (expression.type.isUnit()) 0 else 1)
            return expression
        }

        /** The statements of a block: a `val` that a `select` initialises takes the values itself; a `select` among the first [unused] has no value. */
        private fun list(statements: MutableList<IrStatement>, unused: Int) {
            var i = 0
            var end = unused
            while (i < statements.size) {
                val s = statements[i]
                val v = (s as? IrVariable)?.let { d -> valued(d.initializer)?.takeUnless { declares(it, d.name) } }
                if (v != null) {
                    s.initializer = null
                    v.transformChildrenVoid(this)
                    statement(v, store(s))
                    statements.add(++i, v)
                    end++
                } else {
                    val without = if (i < end) (s as? IrExpression)?.let { dropped.drop(it) } else null
                    statements[i] = (without ?: s).transform(this, null) as IrStatement
                }
                i++
            }
        }

        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            val c = valued(expression) ?: return expression
            val t = variable(c, c.type)
            statement(c, store(t))
            return IrBlockImpl(c.startOffset, c.endOffset, t.type, null, listOf(t, c, IrGetValueImpl(c.startOffset, c.endOffset, t.type, t.symbol)))
        }

        override fun visitSetValue(expression: IrSetValue): IrExpression {
            val v = expression.symbol.owner as? IrVariable
            val c = valued(expression.value)
            if (v == null || c == null || declares(c, v.name)) return super.visitSetValue(expression)
            c.transformChildrenVoid(this)
            statement(c, store(v))
            return c
        }
    }
}
