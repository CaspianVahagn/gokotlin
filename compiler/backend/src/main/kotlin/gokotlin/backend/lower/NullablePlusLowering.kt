package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrStringConcatenationImpl
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-725: `s + x` of a nullable `String` (the stdlib's `String?.plus`) is the string template `"$s$x"`, which prints `null` for a null on either side and keeps the order of
 * the effects as Kotlin has it (P-692); every later pass knows templates. `+` of a non-null `String` is its member and is not touched. It runs before the inliners.
 */
class NullablePlusLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        module.transformChildrenVoid(object : IrElementTransformerVoid() {
            override fun visitCall(expression: IrCall): IrExpression {
                expression.transformChildrenVoid(this)
                if (!isNullablePlus(expression.symbol.owner)) return expression
                val parts = expression.arguments.map { it ?: return expression }
                return IrStringConcatenationImpl(expression.startOffset, expression.endOffset, ctx.irBuiltIns.stringType, parts)
            }
        })
    }

    private fun isNullablePlus(f: IrSimpleFunction): Boolean =
        f.name.asString() == "plus" && f.parent !is IrClass && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin" &&
            f.parameters.size == 2 && f.parameters[0].type.classFqName?.asString() == "kotlin.String"
}
