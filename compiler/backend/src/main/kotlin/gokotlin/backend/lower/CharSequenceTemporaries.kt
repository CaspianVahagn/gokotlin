package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid

/**
 * P-531: the only `CharSequence` is the Go string. Where the body of an inlined stdlib function takes one from a lambda (`replaceFirstChar { }` with an `if` as its
 * result), the values and the locals of the program's function that have this type are `String`s. A parameter or a result of the program's own is not touched: it
 * stays the diagnostic of the type.
 */
class CharSequenceTemporaries : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        fun string(type: IrType): IrType? = if (type.fq() != "kotlin.CharSequence") null else if (type.isMarkedNullable()) ctx.irBuiltIns.stringType.makeNullable() else ctx.irBuiltIns.stringType
        for (file in module.files) {
            if (!UserCode.isUser(file)) continue
            file.acceptVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) {
                    if (element is IrExpression) string(element.type)?.let { element.type = it }
                    element.acceptChildren(this, null)
                }

                override fun visitVariable(declaration: IrVariable) {
                    string(declaration.type)?.let { declaration.type = it }
                    super.visitVariable(declaration)
                }
            })
        }
    }
}
