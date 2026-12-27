package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrPropertyReference
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrFunctionExpressionImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrReturnImpl
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.typeOrNull
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames

/**
 * P-422 (Q1047): `String::length`, `Person::name`, `List<Int>::size` used as a function value, an unbound reference to a property that has a getter, is the lambda
 * `{ x -> x.length }`. The stdlib declares `KProperty1<T, V>` as `(T) -> V` (as Kotlin does), so the frontend accepts it where a function is expected, and the lambda is
 * what the backend knows how to print (a getter of the standard library is an intrinsic call, a getter of the program a field read). Its origin
 * `ADAPTED_FUNCTION_REFERENCE` tells a comparison that Go makes the value anew at each use (P-461). A bound reference (`p::name`) is [BoundReferenceLowering]'s; a
 * reference to a property without a getter, or one that is used as a `KProperty` (`::x.isInitialized`, delegates) is left as it is.
 */
class PropertyReferenceLowering : GoktLowering {
    private companion object {
        val PROPERTY_TYPES = setOf("KProperty0", "KProperty1", "KMutableProperty0", "KMutableProperty1").mapTo(HashSet()) { "kotlin.reflect.$it" }
    }

    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val parents = ArrayList<IrDeclarationParent>()
        val b = ctx.irBuiltIns
        for (file in module.files) {
            parents += file
            file.transformChildrenVoid(object : IrElementTransformerVoid() {
                override fun visitFunction(declaration: IrFunction): IrStatement {
                    parents += declaration
                    try { return super.visitFunction(declaration) } finally { parents.removeAt(parents.size - 1) }
                }

                override fun visitClass(declaration: IrClass): IrStatement {
                    parents += declaration
                    try { return super.visitClass(declaration) } finally { parents.removeAt(parents.size - 1) }
                }

                // P-725: `get` of a property reference is its `invoke` (the value is a Go function)
                override fun visitCall(expression: IrCall): IrExpression {
                    expression.transformChildrenVoid(this)
                    val f = expression.symbol.owner
                    val owner = (f.parent as? IrClass)?.kotlinFqName?.asString() ?: return expression
                    if (f.name.asString() != "get" || owner !in PROPERTY_TYPES) return expression
                    val invoke = b.functionN(expression.arguments.size - 1).functions.single { it.name.asString() == "invoke" }
                    return IrCallImpl(expression.startOffset, expression.endOffset, expression.type, invoke.symbol, 0, IrStatementOrigin.INVOKE, null).also {
                        for ((i, a) in expression.arguments.withIndex()) it.arguments[i] = a
                    }
                }

                override fun visitPropertyReference(expression: IrPropertyReference): IrExpression {
                    val getter = expression.getter?.owner
                    val receivers = getter?.parameters?.filter { it.kind == IrParameterKind.DispatchReceiver || it.kind == IrParameterKind.ExtensionReceiver }.orEmpty()
                    val refType = expression.type as? IrSimpleType
                    val args = refType?.arguments.orEmpty()
                    if (getter == null || receivers.size != 1 || expression.arguments.any { it != null } || args.size != 2 || expression.origin == IrStatementOrigin.PROPERTY_REFERENCE_FOR_DELEGATE) return super.visitPropertyReference(expression)
                    val from = args[0].typeOrNull ?: return super.visitPropertyReference(expression)
                    val to = args[1].typeOrNull ?: return super.visitPropertyReference(expression)
                    val at = expression
                    val fn = b.irFactory.buildFun {
                        name = SpecialNames.ANONYMOUS
                        origin = IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA
                        visibility = DescriptorVisibilities.LOCAL
                        returnType = to
                        startOffset = at.startOffset
                        endOffset = at.endOffset
                    }
                    fn.parent = parents.last()
                    val x = fn.addValueParameter { name = Name.identifier("it"); type = from; startOffset = at.startOffset; endOffset = at.endOffset }
                    val call = IrCallImpl(at.startOffset, at.endOffset, to, getter.symbol, 0, null, null)
                    call.arguments[receivers[0].indexInParameters] = IrGetValueImpl(at.startOffset, at.endOffset, x.symbol)
                    fn.body = b.irFactory.createBlockBody(at.startOffset, at.endOffset).also { it.statements += IrReturnImpl(at.startOffset, at.endOffset, b.nothingType, fn.symbol, call) }
                    return IrFunctionExpressionImpl(at.startOffset, at.endOffset, b.functionN(1).typeWith(from, to), fn, IrStatementOrigin.ADAPTED_FUNCTION_REFERENCE)
                }
            })
            parents.clear()
        }
    }
}
