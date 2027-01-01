package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-503: the object `Random.Default` (written `Random`) is `rt.DefaultRandom`, a `*rt.Random` as any other: a call on it is the member of `Random` on the value
 * `defaultRandom()` of the stdlib, the object as a value is that too. Runs before the passes that make the members of a companion object package functions.
 */
class RandomDefaultLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val value = module.files.filter { it.packageFqName.asString() == "kotlin.random" }.flatMap { it.declarations }
            .filterIsInstance<IrSimpleFunction>().firstOrNull { it.name.asString() == "defaultRandom" }?.symbol ?: return
        val rewriter = object : IrElementTransformerVoid() {
            override fun visitCall(expression: IrCall): IrExpression {
                val f = expression.symbol.owner
                if ((f.parent as? IrClass)?.kotlinFqName?.asString() == DEFAULT && f.isFakeOverride) {
                    f.overriddenSymbols.singleOrNull()?.let { member ->
                        val call = IrCallImpl(expression.startOffset, expression.endOffset, expression.type, member, expression.typeArguments.size, expression.origin, null)
                        for (i in expression.arguments.indices) call.arguments[i] = expression.arguments[i]
                        for (i in expression.typeArguments.indices) call.typeArguments[i] = expression.typeArguments[i]
                        return super.visitCall(call)
                    }
                }
                return super.visitCall(expression)
            }

            override fun visitGetObjectValue(expression: IrGetObjectValue): IrExpression =
                if (expression.symbol.owner.kotlinFqName.asString() != DEFAULT) expression
                // its type is `Random`: a temporary that holds it needs a Go type (`deque.indices.random()`, P-877)
                else IrCallImpl(expression.startOffset, expression.endOffset, value.owner.returnType, value, 0, null, null)
        }
        for (file in module.files) file.transformChildrenVoid(rewriter)
    }

    private companion object {
        const val DEFAULT = "kotlin.random.Random.Default"
    }
}
