package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * S3-16: `val x by lazy { ... }` reads its value through the delegate operator `Lazy<T>.getValue(thisRef, property)` (the getter of the property
 * is `return getValue(this.x$delegate, this, ::x)`). The operator exists for the frontend only: its property reference has no Go form, and the
 * value of the Lazy is the Go method `Get()` of rt.Lazy (stdlib/src/kotlin/Lazy.kt). This pass replaces each such call by the read of the
 * `value` property of the Lazy (an intrinsic, `Get()`), the delegate being its receiver. Any other delegate is left as it is; the codegen
 * reports it.
 *
 * Runs after [ClassLowering] (the delegate field is initialised there) and before the other passes, so that none of them sees the operator.
 */
class DelegationLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) file.transformChildrenVoid(object : IrElementTransformerVoid() {
            override fun visitCall(expression: IrCall): IrExpression {
                expression.transformChildrenVoid(this)
                if (!isLazyDelegateRead(expression)) return expression
                val delegate = expression.arguments[0] ?: return expression
                val lazy = delegate.type.classOrNull?.owner ?: return expression
                val value = lazy.declarations.filterIsInstance<IrProperty>().firstOrNull { it.name.asString() == "value" } ?: return expression
                val getter = value.getter ?: return expression
                val read = IrCallImpl(expression.startOffset, expression.endOffset, expression.type, getter.symbol, typeArgumentsCount = 0, origin = IrStatementOrigin.GET_PROPERTY)
                read.arguments[0] = delegate
                return read
            }
        })
    }

    /** `getValue` of the stdlib (package `kotlin`) on a `Lazy`: the delegate operator of `by lazy` (S3-16). */
    private fun isLazyDelegateRead(c: IrCall): Boolean {
        val f = c.symbol.owner
        return f.name.asString() == "getValue" && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin" &&
            c.arguments.firstOrNull()?.let { TypeMapper.isLazy(it.type) } == true
    }
}
