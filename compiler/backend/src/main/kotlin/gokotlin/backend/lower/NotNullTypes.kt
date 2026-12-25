package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstKind
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-478: `x!!` has a non-null type. Where the expected type is nullable (`v = m["b"]!!` of a `var v: Int?`) fir2ir gives the `CHECK_NOT_NULL` call that nullable
 * type, so the code generator would take the value for a box already and not box it.
 * P-497: `null as T?` is the constant `null` of the type `T?` (there is nothing to test).
 */
class NotNullTypes : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        module.transformChildrenVoid(object : IrElementTransformerVoid() {
            override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
                expression.transformChildrenVoid(this)
                val cast = expression.operator == IrTypeOperator.CAST || expression.operator == IrTypeOperator.SAFE_CAST
                return if (cast && expression.typeOperand.isMarkedNullable() && (expression.argument as? IrConst)?.kind == IrConstKind.Null)
                    IrConstImpl.constNull(expression.startOffset, expression.endOffset, expression.typeOperand) else expression
            }
        })
        module.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

            override fun visitCall(expression: IrCall) {
                expression.acceptChildrenVoid(this)
                val f = expression.symbol.owner
                if (expression.type.isMarkedNullable() && f.name.asString() == "CHECK_NOT_NULL" && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.internal.ir") {
                    expression.type = expression.type.makeNotNull()
                }
            }
        })
    }
}
