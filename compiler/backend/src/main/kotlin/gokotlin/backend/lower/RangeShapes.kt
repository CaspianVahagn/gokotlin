package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstKind
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.properties

/**
 * `first` ... `last` walked by [step] (absolute value) upwards or downwards. [exclusive]: `last` itself is not visited (up only). [reversed]: written as `(last..first).reversed()`,
 * so Kotlin evaluates `last` first. [until] (P-649): the bound `b` of an `a until b` that may hold the smallest value of its type ([RangeShapes.mayBeLeast]), for which Kotlin makes
 * the empty range `1..0`: `last` itself when [exclusive], and the `b` of `first`, which is `b - 1`, in the [reversed] one.
 */
internal class Prog(val first: IrExpression, val last: IrExpression, val down: Boolean, val exclusive: Boolean, val step: Long, val at: IrElement, val reversed: Boolean = false, val until: IrExpression? = null)

/**
 * The range expressions the backend reads apart, since a range is never a Go value (S1-04): `a..b`, `a until b`, `a..<b`, `b downTo a`, each with
 * `step <constant>`, `reversed()` of those with step 1, and `xs.indices` / `s.indices`. Shared by [ForLoopsLowering] (a `for` over one, and `progressionCount`)
 * and [RangeValueLowering] (P-440: `first` / `last` / `step` / `isEmpty()` / `count()` of one written at the call or kept in a local `val`).
 * [report] receives the diagnostic of an expression that is a range of an unsupported shape (a non-constant step, ...); [where] names the place in it
 * (`"in a for loop"`).
 */
internal class RangeShapes(private val ctx: GoktContext, private val where: String, private val report: (IrElement, String) -> Unit) {

    fun progression(e: IrExpression): Prog? {
        simpleRange(e)?.let { return Prog(it.first, it.last, down = false, exclusive = it.exclusive, step = 1, at = e, until = it.last.takeIf { b -> it.exclusive && mayBeLeast(b) }) }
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
                return Prog(inner.first, inner.last, inner.down, inner.exclusive, n, e, inner.reversed, inner.until)
            }
            isRangesFunction(e, "reversed") && args.size == 1 -> {
                val inner = progression(args[0]!!) ?: return null
                if (inner.step != 1L) { report(e, "reversed() of a stepped progression (its first element is not the last bound)"); return null }
                return when {
                    // `(a until b).reversed().reversed()` is `a until b`
                    inner.down && inner.until != null -> Prog(inner.last, inner.until, down = false, exclusive = true, step = 1, at = e, until = inner.until)
                    inner.down -> Prog(inner.last, inner.first, down = false, exclusive = false, step = 1, at = e, reversed = !inner.reversed)
                    else -> Prog(if (inner.exclusive) minusOne(inner.last) ?: return null else inner.last, inner.first, down = true, exclusive = false, step = 1, at = e, reversed = !inner.reversed, until = inner.until)
                }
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

    /**
     * P-649 (Q1125): whether [b], the bound of an `a until b`, may hold the smallest value of its type, so that `b - 1` wraps around. No for a constant, a size, a length, a
     * smaller integer converted, and what small arithmetic makes of those ([bits]), also through a `val`. The unsigned types have no `b - 1` at all ([minusOne]).
     */
    fun mayBeLeast(b: IrExpression): Boolean {
        val c = (b as? IrConst)?.value
        return when (b.type.fq()) {
            "kotlin.Int", "kotlin.Long" -> if (c is Number) c.toLong() == Long.MIN_VALUE else bits(b, 0).let { it == null || it > 62 }
            "kotlin.Char" -> c == null || c == '\u0000'
            else -> false
        }
    }

    /** An upper limit of the bits of the absolute value of the integer [e]; null when it may be any value. */
    private fun bits(e: IrExpression, depth: Int): Int? {
        if (depth > 8) return null
        fun of(x: IrExpression?): Int? = x?.let { bits(it, depth + 1) }
        if (e is IrConst) return when (val v = e.value) { is Number -> 64 - java.lang.Long.numberOfLeadingZeros(if (v.toLong() < 0) v.toLong().inv() + 1 else v.toLong()); is Char -> 16; else -> null }
        if (e is IrGetValue) return (e.symbol.owner as? IrVariable)?.takeIf { !it.isVar }?.let { of(it.initializer) }
        if (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST) return of(e.argument)
        val call = e as? IrCall ?: return null
        val f = call.symbol.owner
        if (isConstRead(call)) return of((f.correspondingPropertySymbol?.owner?.backingField?.initializer)?.expression)
        val args = call.arguments
        val owner = (f.parent as? IrClass)?.kotlinFqName?.asString()
        val library = generateSequence(f.parent) { (it as? IrDeclaration)?.parent }.firstNotNullOfOrNull { (it as? IrPackageFragment)?.packageFqName?.asString() }.let { it == "kotlin" || it?.startsWith("kotlin.") == true }
        return when (f.name.asString()) {
            "<get-size>", "<get-length>", "<get-lastIndex>" -> SIZE_BITS.takeIf { library }
            "plus", "minus" -> if (owner in INTEGERS && args.size == 2) of(args[0])?.let { l -> of(args[1])?.let { r -> maxOf(l, r) + 1 } } else null
            "times" -> if (owner in INTEGERS && args.size == 2) of(args[0])?.let { l -> of(args[1])?.let { r -> l + r } } else null
            "unaryMinus", "unaryPlus" -> if (owner in INTEGERS) of(args[0]) else null
            "div" -> if (owner in INTEGERS) of(args[0]) else null
            "rem" -> if (owner in INTEGERS && args.size == 2) of(args[1]) ?: of(args[0]) else null
            "toInt", "toLong", "<get-code>" -> if (args.size != 1) null else when (args[0]?.type?.fq()) {
                "kotlin.Byte", "kotlin.Short", "kotlin.UByte", "kotlin.UShort", "kotlin.Char" -> 32
                "kotlin.Int", "kotlin.Long" -> of(args[0])
                else -> null
            }
            else -> null
        }
    }

    /** P-700: true for a signed integer whose absolute value is at most 2^62: a loop from it to any end cannot come round to it again. */
    fun isSmall(e: IrExpression): Boolean = e.type.fq() in INTEGERS && bits(e, 0).let { it != null && it <= 62 }

    private companion object {
        /** No list, text or map has 2^48 elements. */
        const val SIZE_BITS = 48
        val INTEGERS = setOf("kotlin.Int", "kotlin.Long")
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
