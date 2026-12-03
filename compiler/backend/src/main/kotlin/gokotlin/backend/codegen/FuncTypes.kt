package gokotlin.backend.codegen

import gokotlin.goast.GoType
import gokotlin.goast.Param
import gokotlin.goast.Signature
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable

/**
 * Kotlin function types -> Go `func` types (S1-07). `(A, B) -> R` is `kotlin.Function2<A, B, R>` in IR (synthesized by FIR), a
 * callable reference has the type `kotlin.reflect.KFunction2<A, B, R>`; both are the same Go type. `Unit` as the result type
 * means no Go result at all (D9); a function type as a *value* of a generic `R` is S3.
 */
object FuncTypes {
    private val FUNCTION = Regex("kotlin\\.(reflect\\.K)?Function(\\d+)")

    /** True for `kotlin.FunctionN` / `kotlin.reflect.KFunctionN`, the owners of the `invoke` that a call `f(x)` resolves to. */
    fun isFunctionClass(fq: String?): Boolean = fq != null && FUNCTION.matches(fq)

    /** True for a function type, nullable or not: `(() -> Unit)?` is the same nilable Go `func` (Q47, ADR-0021). */
    fun isFunctionType(type: IrType): Boolean = type is IrSimpleType && FUNCTION.matches(type.classFqName?.asString() ?: "")

    /** Null when [type] is not a function type (nullable ones are the same nilable Go `func`) or one of its parts has no Go mapping ([mapper] decides). */
    fun map(type: IrType, mapper: (IrType) -> GoType?): GoType? {
        if (type !is IrSimpleType) return null
        val fq = type.classFqName?.asString() ?: return null
        val m = FUNCTION.matchEntire(fq) ?: return null
        val n = m.groupValues[2].toInt()
        if (type.arguments.size != n + 1) return null
        val parts = type.arguments.map { (it as? IrTypeProjection)?.type ?: return null }
        val params = parts.take(n).map { Param(null, mapper(it) ?: return null) }
        val ret = parts.last()
        val results = if (isUnit(ret)) emptyList() else listOf(Param(null, mapper(ret) ?: return null))
        return GoType.Func(Signature(params, results))
    }

    private fun isUnit(t: IrType): Boolean = t is IrSimpleType && !t.isMarkedNullable() && t.classFqName?.asString() == "kotlin.Unit"
}
