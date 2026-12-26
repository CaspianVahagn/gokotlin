package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.InternalSymbolFinderAPI
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * P-647: `ch.tryReceive()` whose value nothing uses is a `select` that takes a value when one is there, `select { case <-ch: default: }`, without the variable of the
 * inlined `tryReceive`: the call becomes `gokotlin.internal.dropReceive`. It runs before the inliner; `trySend` needs none of this ([SelectValueLowering]).
 */
class DroppedReceiveLowering : GoktLowering {
    @OptIn(InternalSymbolFinderAPI::class)
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val helpers by lazy {
            ctx.irBuiltIns.symbolFinder.findFunctions(CallableId(FqName("gokotlin.internal"), Name.identifier("dropReceive")))
                .associateBy { s -> s.owner.parameters.first { it.kind == IrParameterKind.ExtensionReceiver }.type.classFqName }
        }
        val dropped = DroppedValues(ctx.irBuiltIns) { c ->
            val f = c.symbol.owner
            if (f.name.asString() != "tryReceive" || (f.parent as? IrPackageFragment)?.packageFqName?.asString() != "kotlin") return@DroppedValues null
            val receiver = f.parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }?.type?.classFqName
            val helper = helpers[receiver] ?: return@DroppedValues null
            IrCallImpl(c.startOffset, c.endOffset, ctx.irBuiltIns.unitType, helper, 1).also {
                it.arguments[0] = c.arguments[0]
                it.typeArguments[0] = c.typeArguments[0]
            }
        }
        for (file in module.files) file.transformChildrenVoid(object : IrElementTransformerVoid() {
            private fun statements(list: MutableList<IrStatement>, unused: Int) {
                for (i in 0 until unused) (list[i] as? IrExpression)?.let { s -> dropped.drop(s)?.let { list[i] = it } }
            }

            override fun visitBlockBody(body: IrBlockBody): IrBody {
                statements(body.statements, body.statements.size)
                body.transformChildrenVoid(this)
                return body
            }

            override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
                statements(expression.statements, expression.statements.size - if (expression.type == ctx.irBuiltIns.unitType) 0 else 1)
                expression.transformChildrenVoid(this)
                return expression
            }

            override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
                if (expression.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) dropped.drop(expression.argument)?.let { expression.argument = it }
                expression.transformChildrenVoid(this)
                return expression
            }
        })
    }
}
