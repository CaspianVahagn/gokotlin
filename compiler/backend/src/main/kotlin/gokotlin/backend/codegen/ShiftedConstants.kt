package gokotlin.backend.codegen

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoConstants
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrExpression
import java.util.Collections
import java.util.IdentityHashMap

/**
 * P-831: the shifts of an `Int` constant by a variable (`1 shl n`) that a conversion is around. An untyped constant on the left of such a shift has no type of its own in Go: it
 * takes the one that the shift would have, so `float64(1 << n)` shifts a float64, which Go refuses, and `int8(300 >> n)` an int8, which 300 does not fit. There the constant is
 * written as the `Int` that it is in Kotlin, `float64(int(1) << n)`; everywhere else, `1 << n`, Go gives it the type `int` itself.
 */
class ShiftedConstants {
    /** Lookups only. */
    private val typed: MutableSet<IrCall> = Collections.newSetFromMap(IdentityHashMap())

    /** The constant on the left of the shift [c] needs its type. */
    fun needsType(c: IrCall): Boolean = c in typed

    /** To be called before the arguments of [c], a member of a number, are written. */
    fun argumentsOf(c: IrCall) {
        val types = (c.arguments.map { it?.type } + c.type).mapNotNull { TypeMapper.fqName(it ?: return@mapNotNull null) }.filter { it in Operators.NUMERIC || it == "kotlin.Char" }.distinct()
        val target = types.firstOrNull { it != "kotlin.Int" } ?: return
        // the same 64 bits
        if (target != "kotlin.Long") for (a in c.arguments) if (a != null && a !is IrConst) shifts(a, target, a)
    }

    private fun shifts(e: IrExpression, target: String, whole: IrExpression) {
        if (e !is IrCall || TypeMapper.fqName(e.type) != "kotlin.Int" || GoConstants.of(e) != null) return
        val kind = Builtins.classify(e.symbol.owner, e.arguments.size) as? CalleeKind.Primitive ?: return
        if (kind.owner != "kotlin.Int" || kind.name !in OPERATORS) return
        val shift = kind.name == "shl" || kind.name == "shr"
        val left = if (shift) GoConstants.of(e.arguments[0])?.int else null
        if (left == null) { if (shift) shifts(e.arguments[0]!!, target, whole) else e.arguments.forEach { it?.let { a -> shifts(a, target, whole) } }; return }
        // the low bits of a left shift are the same in every integer type that has the constant
        if (e !== whole || kind.name != "shl" || left.signum() < 0 || GoConstants.wrap(left, target) != left) typed += e
    }

    private companion object {
        /** The operators that Go writes over untyped operands as an untyped expression; any other member has a type. */
        val OPERATORS = setOf("plus", "minus", "times", "div", "rem", "and", "or", "xor", "inv", "unaryMinus", "unaryPlus", "inc", "dec", "shl", "shr")
    }
}
