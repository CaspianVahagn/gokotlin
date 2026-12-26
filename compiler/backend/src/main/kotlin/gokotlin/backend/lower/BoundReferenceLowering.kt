package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrPropertyReference
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrFunctionExpressionImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrReturnImpl
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.typeOrNull
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames

/**
 * P-644 (GG-002): the bound references that have no Go method value, as the lambda that Kotlin's reference stands for:
 * - `v::x` of a property with a getter is `{ v.x }`;
 * - `v::show` that is adapted (defaults left out, a `vararg`, the result dropped), which arrives as `{ fun adapter(receiver, p0) = receiver.show(p0); v::adapter }`, is `{ p0 -> v.show(p0) }`.
 *
 * Kotlin evaluates the receiver once, where the reference is: a receiver that a later read could find changed, or that runs code, is held in a temporary in front of the lambda
 * (`run { val t = make(); { t.show() } }`). The lambda keeps the origin `ADAPTED_FUNCTION_REFERENCE`: Kotlin finds two such references equal, two Go funcs never are, so
 * a comparison is reported as for any reference that is made at its use (P-461). A plain bound function reference is the Go method value (`v.Dot`), and an unbound property
 * reference has [PropertyReferenceLowering]. `::x.isInitialized` needs the reference itself.
 */
class BoundReferenceLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) Lowerer(ctx, file).let { file.transformChildrenVoid(it) }
    }

    private class Lowerer(ctx: GoktContext, file: IrFile) : IrElementTransformerVoid() {
        private val b = ctx.irBuiltIns
        private val parents = arrayListOf<IrDeclarationParent>(file)

        override fun visitFunction(declaration: IrFunction): IrStatement = within(declaration) { super.visitFunction(declaration) }

        override fun visitClass(declaration: IrClass): IrStatement = within(declaration) { super.visitClass(declaration) }

        private inline fun within(p: IrDeclarationParent, body: () -> IrStatement): IrStatement {
            parents += p
            try { return body() } finally { parents.removeAt(parents.size - 1) }
        }

        override fun visitCall(expression: IrCall): IrExpression {
            val initialized = expression.symbol.owner.let { it.correspondingPropertySymbol?.owner?.name?.asString() == "isInitialized" && it.parent !is IrClass }
            return if (initialized && expression.arguments.any { it is IrPropertyReference }) expression else super.visitCall(expression)
        }

        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            super.visitContainerExpression(expression)
            if (expression !is IrBlock || expression.origin != IrStatementOrigin.ADAPTED_FUNCTION_REFERENCE || expression.statements.size != 2) return expression
            val adapter = expression.statements[0] as? IrSimpleFunction ?: return expression
            val reference = expression.statements[1] as? IrFunctionReference ?: return expression
            val i = reference.arguments.indexOfFirst { it != null }
            if (i < 0 || adapter.isSuspend || reference.symbol != adapter.symbol || reference.arguments.count { it != null } != 1) return expression
            val receiver = adapter.parameters[i]
            return captured(reference.arguments[i]!!, receiver.type) { read ->
                adapter.parameters = adapter.parameters.filter { it !== receiver }
                adapter.name = SpecialNames.ANONYMOUS
                adapter.origin = IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA
                adapter.body?.transformChildrenVoid(object : IrElementTransformerVoid() {
                    override fun visitGetValue(expression: IrGetValue): IrExpression = if (expression.symbol == receiver.symbol) read() else super.visitGetValue(expression)
                })
                lambda(expression, adapter)
            }
        }

        override fun visitPropertyReference(expression: IrPropertyReference): IrExpression {
            super.visitPropertyReference(expression)
            val getter = expression.getter?.owner ?: return expression
            val receivers = getter.parameters.filter { it.kind == IrParameterKind.DispatchReceiver || it.kind == IrParameterKind.ExtensionReceiver }
            val to = (expression.type as? IrSimpleType)?.arguments?.singleOrNull()?.typeOrNull
            val bound = receivers.singleOrNull()?.let { expression.arguments.getOrNull(it.indexInParameters) }
            if (bound == null || to == null || expression.origin == IrStatementOrigin.PROPERTY_REFERENCE_FOR_DELEGATE) return expression
            return captured(bound, bound.type) { read ->
                val fn = b.irFactory.buildFun {
                    name = SpecialNames.ANONYMOUS
                    origin = IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA
                    visibility = DescriptorVisibilities.LOCAL
                    returnType = to
                    startOffset = expression.startOffset
                    endOffset = expression.endOffset
                }
                fn.parent = parents.last()
                val call = IrCallImpl(expression.startOffset, expression.endOffset, to, getter.symbol, 0, null, null)
                call.arguments[receivers[0].indexInParameters] = read()
                fn.body = b.irFactory.createBlockBody(expression.startOffset, expression.endOffset).also { it.statements += IrReturnImpl(expression.startOffset, expression.endOffset, b.nothingType, fn.symbol, call) }
                lambda(expression, fn)
            }
        }

        private fun lambda(at: IrExpression, f: IrSimpleFunction): IrExpression =
            IrFunctionExpressionImpl(at.startOffset, at.endOffset, b.functionN(f.parameters.size).typeWith(f.parameters.map { it.type } + f.returnType), f, IrStatementOrigin.ADAPTED_FUNCTION_REFERENCE)

        /** The lambda that [make] builds, which reads the value of [receiver] by the expressions of its argument: [receiver] again when every read finds the same, else a temporary of [type]. */
        private fun captured(receiver: IrExpression, type: IrType, make: (() -> IrExpression) -> IrExpression): IrExpression {
            if (isStable(receiver)) return make { receiver.deepCopyWithSymbols() }
            val tmp = buildVariable(parents.last(), receiver.startOffset, receiver.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("receiver"), type)
            tmp.initializer = receiver
            val lambda = make { IrGetValueImpl(receiver.startOffset, receiver.endOffset, tmp.symbol) }
            return IrBlockImpl(receiver.startOffset, receiver.endOffset, lambda.type, null, listOf(tmp, lambda))
        }

        private fun isStable(e: IrExpression): Boolean = when (e) {
            is IrGetValue -> e.symbol.owner.let { it is IrValueParameter || it is IrVariable && !it.isVar }
            is IrConst -> true
            is IrTypeOperatorCall -> e.operator == IrTypeOperator.IMPLICIT_CAST && isStable(e.argument)
            else -> false
        }
    }
}
