package gokotlin.backend.codegen

import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/**
 * P-481: what an `equals(other: Any?)` that the program writes does with its argument, which `rt.Equals` may give as the box of a nullable value: [types] are the (non-null)
 * types it is tested for or cast to, in order; [escapes] is true when it goes anywhere else (`same(other)`, `"$other"`, a test for `Number`), where the value itself must be
 * seen. `==` with another value and `===` read a box as its value (`rt.Equals`) and are neither.
 */
class EqualsArgument private constructor(val types: Set<IrType>, val escapes: Boolean) {
    companion object {
        fun of(f: IrFunction, param: IrValueParameter): EqualsArgument {
            val types = LinkedHashSet<IrType>()
            var escapes = false
            // the subject of a `when` is a temporary that holds the argument
            val names = HashSet<IrValueSymbol>().apply { add(param.symbol) }
            fun isArgument(e: IrExpression?) = e is IrGetValue && e.symbol in names
            fun cast(t: IrType) {
                val value = if (t.isMarkedNullable()) t.makeNotNull() else t
                if (TypeMapper.isGoAny(value) || TypeMapper.isNumber(value) || TypeMapper.isTypeParam(value)) escapes = true else types += value
            }
            f.body?.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)

                override fun visitVariable(declaration: IrVariable) {
                    if (!declaration.isVar && isArgument(declaration.initializer)) names += declaration.symbol else super.visitVariable(declaration)
                }

                override fun visitTypeOperator(expression: IrTypeOperatorCall) {
                    if (isArgument(expression.argument)) cast(expression.typeOperand) else super.visitTypeOperator(expression)
                }

                override fun visitCall(expression: IrCall) {
                    val equality = expression.symbol.owner.name.asString().let { it == "EQEQ" || it == "EQEQEQ" }
                    if (!equality) return super.visitCall(expression)
                    expression.arguments.forEach { a -> if (!isArgument(a)) a?.accept(this, null) }
                }

                override fun visitGetValue(expression: IrGetValue) {
                    if (isArgument(expression)) escapes = true
                }
            }, null)
            return EqualsArgument(types, escapes)
        }
    }
}
