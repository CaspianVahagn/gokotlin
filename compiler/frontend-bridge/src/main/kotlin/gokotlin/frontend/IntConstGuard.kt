package gokotlin.frontend

import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.types.resolvedType
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
import org.jetbrains.kotlin.name.StandardClassIds

/**
 * S0-09b: the fallback of [IntConstRewriter]. A const expression the 64-bit evaluator does not know may have been folded by the
 * frontend with 32-bit `Int` arithmetic, which is only possible through a call typed `Int`/`Short`/`Byte` (`a + b`, `x.toInt()`,
 * `x shl n`); literals and string/boolean constants are exact. [firstInt32Call] finds the first such call.
 */
internal object IntConstGuard {
    fun firstInt32Call(e: FirExpression): FirFunctionCall? {
        var found: FirFunctionCall? = null
        e.accept(object : FirVisitorVoid() {
            override fun visitElement(element: FirElement) {
                if (found == null) element.acceptChildren(this)
            }

            override fun visitFunctionCall(functionCall: FirFunctionCall) {
                val c = functionCall.resolvedType.classId
                if (found == null && (c == StandardClassIds.Int || c == StandardClassIds.Short || c == StandardClassIds.Byte)) found = functionCall
                else visitElement(functionCall)
            }
        })
        return found
    }
}
