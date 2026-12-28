package gokotlin.frontend

import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrRichFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrRichPropertyReference
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrFunctionReferenceImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrLocalDelegatedPropertyReferenceImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrPropertyReferenceImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrReturnImpl
import org.jetbrains.kotlin.ir.symbols.IrFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrLocalDelegatedPropertySymbol
import org.jetbrains.kotlin.ir.symbols.IrPropertySymbol
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-514: callable references in the shape of Kotlin 2.4. From 2.5 on, fir2ir makes every `::f` a rich reference (KT-86453): the target, the bound values and a function
 * with the call written out. The lowerings and the code generation want to know the target (`::f` is the Go function `f`, `x::f` a method value) and read it from
 * `IrFunctionReference` / `IrPropertyReference`, which the IR of 2.5 still has. A rich reference has all of it:
 * - `::f`, `x::f`: a reference to `f` with the bound receiver as its argument and the type arguments of the written-out call;
 * - `::f` that needs an adapter (default or `vararg` arguments, `Unit` result, `suspend`): a block of the adapter and a reference to it, as before;
 * - a function value given where `suspend () -> T` or `() -> Unit` is expected, and the constructor of a `fun interface`: such a block too, with their own origins.
 *
 * A reference to a function with context parameters was rich in 2.4 as well and stays so. The bodies made by fir2ir have no offsets in 2.5; they get those of the reference,
 * for the `//line` directives.
 */
internal object PlainReferences {
    fun run(module: IrModuleFragment) = module.transformChildrenVoid(Transformer)

    private object Transformer : IrElementTransformerVoid() {
        override fun visitRichFunctionReference(expression: IrRichFunctionReference): IrExpression {
            expression.transformChildrenVoid(this)
            val invoke = expression.invokeFunction
            place(invoke, expression)
            val target = expression.reflectionTargetSymbol
            val origin = when {
                expression.origin == IrStatementOrigin.FUN_INTERFACE_CONSTRUCTOR_REFERENCE || expression.origin == IrStatementOrigin.FUNCTION_TYPE_EXPRESSION_CONVERSION -> expression.origin
                target == null || target.owner.hasContext() -> return expression
                invoke.origin == IrDeclarationOrigin.ADAPTER_FOR_CALLABLE_REFERENCE -> IrStatementOrigin.ADAPTED_FUNCTION_REFERENCE
                else -> null
            }
            if (origin == null) {
                val call = writtenCall(invoke, target!!) ?: return expression
                return IrFunctionReferenceImpl(expression.startOffset, expression.endOffset, expression.type, target, call.typeArguments.size)
                    .also { it.takeTypeArguments(call); it.bind(target.owner, expression.boundValues) }
            }
            if (expression.boundValues.isNotEmpty()) invoke.parameters.first().kind = IrParameterKind.ExtensionReceiver
            val reference = IrFunctionReferenceImpl(expression.startOffset, expression.endOffset, expression.type, invoke.symbol, 0, target, origin)
            expression.boundValues.forEachIndexed { i, v -> reference.arguments[i] = v }
            return IrBlockImpl(expression.startOffset, expression.endOffset, expression.type, origin, listOf(invoke, reference))
        }

        override fun visitRichPropertyReference(expression: IrRichPropertyReference): IrExpression {
            expression.transformChildrenVoid(this)
            place(expression.getterFunction, expression)
            expression.setterFunction?.let { place(it, expression) }
            return when (val target = expression.reflectionTargetSymbol) {
                is IrLocalDelegatedPropertySymbol -> target.owner.let { p ->
                    IrLocalDelegatedPropertyReferenceImpl(expression.startOffset, expression.endOffset, expression.type, target, p.delegate!!.symbol, p.getter.symbol, p.setter?.symbol, expression.origin)
                }
                is IrPropertySymbol -> {
                    val getter = target.owner.getter?.symbol ?: return expression
                    if (getter.owner.hasContext()) return expression
                    // the read of a `const val` is its value here: fir2ir has inlined it; a constant has no type parameters
                    val call = writtenCall(expression.getterFunction, getter) ?: if (target.owner.isConst) null else return expression
                    IrPropertyReferenceImpl(expression.startOffset, expression.endOffset, expression.type, target, call?.typeArguments?.size ?: 0, null, getter, expression.setterFunction?.let { target.owner.setter?.symbol }, expression.origin)
                        .also { if (call != null) it.takeTypeArguments(call); it.bind(getter.owner, expression.boundValues) }
                }
                else -> expression
            }
        }
    }

    private fun IrFunction.hasContext() = parameters.any { it.kind == IrParameterKind.Context }

    /** The call of [target] that [f] returns, below the casts to the result type of the function type. */
    private fun writtenCall(f: IrSimpleFunction, target: IrFunctionSymbol): IrFunctionAccessExpression? {
        var e = ((f.body as? IrBlockBody)?.statements?.lastOrNull()).let { if (it is IrReturn) it.value else it }
        while (e is IrTypeOperatorCall) e = e.argument
        return (e as? IrFunctionAccessExpression)?.takeIf { it.symbol == target }
    }

    private fun IrMemberAccessExpression<*>.takeTypeArguments(call: IrFunctionAccessExpression) {
        for (i in call.typeArguments.indices) typeArguments[i] = call.typeArguments[i]
    }

    /** A bound receiver, there is at most one, is the dispatch receiver if the target has one (`x::member`), else the extension receiver. */
    private fun IrMemberAccessExpression<*>.bind(target: IrFunction, bound: List<IrExpression>) {
        val receiver = bound.singleOrNull() ?: return
        val i = target.parameters.indexOfFirst { it.kind == IrParameterKind.DispatchReceiver && target !is IrConstructor }
        arguments[if (i >= 0) i else target.parameters.indexOfFirst { it.kind == IrParameterKind.ExtensionReceiver || it.kind == IrParameterKind.DispatchReceiver }] = receiver
    }

    /** The body of a function made for the reference [at]: its offsets, and for `Unit` the call as a statement instead of `return`. */
    private fun place(f: IrSimpleFunction, at: IrExpression) {
        val body = f.body as? IrBlockBody ?: return
        if (body.startOffset < 0) { body.startOffset = at.startOffset; body.endOffset = at.endOffset }
        body.statements.replaceAll { s ->
            if (s !is IrReturn || s.returnTargetSymbol != f.symbol) s
            else if (f.returnType.isUnit()) s.value
            else if (s.startOffset < 0) IrReturnImpl(at.startOffset, at.endOffset, s.type, s.returnTargetSymbol, s.value)
            else s
        }
    }
}
