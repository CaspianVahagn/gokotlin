package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstKind
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.properties

/** `first` ... `last` walked by [step] (absolute value) upwards or downwards. [exclusive]: `last` itself is not visited (up only). */
internal class Prog(val first: IrExpression, val last: IrExpression, val down: Boolean, val exclusive: Boolean, val step: Long, val at: IrElement)

/**
 * The range expressions the backend reads apart, since a range is never a Go value (S1-04): `a..b`, `a until b`, `a..<b`, `b downTo a`, each with
 * `step <constant>`, `reversed()` of those with step 1, and `xs.indices` / `s.indices`. Shared by [ForLoopsLowering] (a `for` over one, and `progressionCount`)
 * and [RangeValueLowering] (P-440: `first` / `last` / `step` / `isEmpty()` / `count()` of one written at the call or kept in a local `val`).
 * [report] receives the diagnostic of an expression that is a range of an unsupported shape (a non-constant step, ...); [where] names the place in it
 * (`"in a for loop"`).
 */
internal class RangeShapes(private val ctx: GoktContext, private val where: String, private val report: (IrElement, String) -> Unit) {

    fun progression(e: IrExpression): Prog? {
        simpleRange(e)?.let { return Prog(it.first, it.last, down = false, exclusive = it.exclusive, step = 1, at = e) }
        val call = e as? IrCall ?: return null
        indicesOf(call)?.let { return it }
        val args = call.arguments
        when {
            isRangesFunction(e, "downTo") && args.size == 2 -> return Prog(args[0]!!, args[1]!!, down = true, exclusive = false, step = 1, at = e)
            isRangesFunction(e, "step") && args.size == 2 -> {
                val inner = progression(args[0]!!) ?: return null
                val s = (args[1] as? IrConst)?.value
                val n = (s as? Number)?.toLong()
                if (n == null) { report(e, "non-constant step $where (only constant steps are supported; the run-time check for step <= 0 arrives with S4)"); return null }
                if (n <= 0) { report(e, "step must be positive, got $n"); return null }
                if (inner.step != 1L) { report(e, "step applied to a progression that already has a step"); return null }
                return Prog(inner.first, inner.last, inner.down, inner.exclusive, n, e)
            }
            isRangesFunction(e, "reversed") && args.size == 1 -> {
                val inner = progression(args[0]!!) ?: return null
                if (inner.step != 1L) { report(e, "reversed() of a stepped progression (its first element is not the last bound)"); return null }
                return if (inner.down) Prog(inner.last, inner.first, down = false, exclusive = false, step = 1, at = e)
                else Prog(if (inner.exclusive) minusOne(inner.last) ?: return null else inner.last, inner.first, down = true, exclusive = false, step = 1, at = e)
            }
        }
        return null
    }

    /** `xs.indices` of a collection or array: `0 until xs.size`; of a String, `0 until length` (the byte count, D7; P-437). */
    fun indicesOf(call: IrCall): Prog? {
        val f = call.symbol.owner
        if (f.name.asString() != "<get-indices>" || call.arguments.size != 1) return null
        val recv = call.arguments[0] ?: return null
        val cls = recv.type.classOrNull?.owner ?: return null
        val countName = if (recv.type.fq() == "kotlin.String") "length" else "size"
        val size = cls.properties.firstOrNull { it.name.asString() == countName }?.getter ?: return null
        val last = IrCallImpl(call.startOffset, call.endOffset, ctx.irBuiltIns.intType, size.symbol, 0, IrStatementOrigin.GET_PROPERTY, null)
        last.arguments[0] = recv
        val zero = IrConstImpl(call.startOffset, call.endOffset, ctx.irBuiltIns.intType, IrConstKind.Int, 0)
        return Prog(zero, last, down = false, exclusive = true, step = 1, at = call)
    }

    /** `e - 1` in the type of [e]: constants are folded, otherwise a call of the type's `minus`. */
    fun minusOne(e: IrExpression): IrExpression? {
        val c = e as? IrConst
        // P-07: an unsigned bound is folded when it is a constant above 0; `x - 1` of anything else could wrap
        if (e.type.fq() in UNSIGNED_TYPES) {
            val n = (c?.value as? Number)?.let { java.math.BigInteger(gokotlin.backend.codegen.Operators.unsignedText(it)) } ?: return null
            if (n.signum() == 0) return null
            return when (c.value) {
                is Int -> IrConstImpl(e.startOffset, e.endOffset, e.type, IrConstKind.Int, (n - java.math.BigInteger.ONE).toInt())
                is Long -> IrConstImpl(e.startOffset, e.endOffset, e.type, IrConstKind.Long, (n - java.math.BigInteger.ONE).toLong())
                else -> null
            }
        }
        when (val v = c?.value) {
            is Int -> if (v != Int.MIN_VALUE) return IrConstImpl(e.startOffset, e.endOffset, e.type, IrConstKind.Int, v - 1)
            is Long -> if (v != Long.MIN_VALUE) return IrConstImpl(e.startOffset, e.endOffset, e.type, IrConstKind.Long, v - 1)
        }
        val cls = e.type.classOrNull?.owner ?: return null
        val minus = cls.functions.firstOrNull { f ->
            f.name.asString() == "minus" && f.parameters.size == 2 &&
                f.parameters[1].type.fq() == (if (cls.name.asString() == "Char") "kotlin.Int" else e.type.fq())
        } ?: return null
        val one: IrExpression = if (cls.name.asString() == "Long") IrConstImpl(e.startOffset, e.endOffset, e.type, IrConstKind.Long, 1L)
        else IrConstImpl(e.startOffset, e.endOffset, ctx.irBuiltIns.intType, IrConstKind.Int, 1)
        val call = IrCallImpl(e.startOffset, e.endOffset, minus.returnType, minus.symbol, 0, IrStatementOrigin.MINUS, null)
        call.arguments[0] = e
        call.arguments[1] = one
        return call
    }
}
