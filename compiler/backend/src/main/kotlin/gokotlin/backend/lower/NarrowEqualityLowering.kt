package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.fqNameWhenAvailable
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-490: fir2ir compares two `Short` / `Byte` values as `Int`s, `x?.toInt() == y?.toInt()` for a nullable operand (what the JVM needs), which Go has no
 * conversion for (`int(x)` of a `*int16`). Where an operand of `==` is such a safe call and both operands are the `toInt()` of one of the two types, the
 * comparison is of the values themselves: the pointers compare as those of `Char?` do (`rt.EqPtr`, `rt.EqVal`). The answer is the same, also where the program
 * wrote the `toInt()` calls, and each operand is still evaluated once and in order.
 */
class NarrowEqualityLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        module.transformChildrenVoid(object : IrElementTransformerVoid() {
            override fun visitCall(expression: IrCall): IrExpression {
                expression.transformChildrenVoid()
                if (expression.symbol != ctx.irBuiltIns.eqeqSymbol || expression.arguments.size != 2) return expression
                val l = widened(expression.arguments[0] ?: return expression) ?: return expression
                val r = widened(expression.arguments[1] ?: return expression) ?: return expression
                if (l.type != r.type || !(l.safe || r.safe)) return expression
                expression.arguments[0] = l.value
                expression.arguments[1] = r.value
                return expression
            }
        })
    }

    /** The `Short` / `Byte` value behind a `toInt()`: its type, the value, and whether the call is the safe call of a nullable one. */
    private class Widened(val type: String, val value: IrExpression, val safe: Boolean)

    private fun widened(e: IrExpression): Widened? {
        if (e is IrCall) return toIntReceiver(e)?.let { (type, value) -> Widened(type, value, safe = false) }
        // `{ val tmp = x; if (tmp == null) null else tmp.toInt() }`
        if (e !is IrBlock || e.origin != IrStatementOrigin.SAFE_CALL || e.statements.size != 2) return null
        val tmp = e.statements[0] as? IrVariable ?: return null
        val call = (e.statements[1] as? IrWhen)?.branches?.lastOrNull()?.result as? IrCall ?: return null
        val (type, _) = toIntReceiver(call) ?: return null
        val value = tmp.initializer ?: return null
        return if (value.type.classFqName?.asString() == type) Widened(type, value, safe = true) else null
    }

    private fun toIntReceiver(call: IrCall): Pair<String, IrExpression>? {
        val f = call.symbol.owner
        if (f.name.asString() != "toInt" || call.arguments.size != 1) return null
        val type = (f.parent as? IrClass)?.fqNameWhenAvailable?.asString()?.takeIf { it == "kotlin.Short" || it == "kotlin.Byte" } ?: return null
        return type to (call.arguments[0] ?: return null)
    }
}
