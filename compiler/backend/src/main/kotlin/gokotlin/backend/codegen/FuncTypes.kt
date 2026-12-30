package gokotlin.backend.codegen

import gokotlin.backend.TypeMapper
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
 * callable reference has the type `kotlin.reflect.KFunction2<A, B, R>`; both are the same Go type
 * (P-644: so has a reference to a property that is held in a `val`, `kotlin.reflect.KProperty1<A, R>`). `Unit` as the result type
 * means no Go result at all (D9); a function type as a *value* of a generic `R` is S3.
 * `suspend (A) -> R` is `kotlin.coroutines.SuspendFunction1<A, R>`: the Go func type of `(A) -> R` with a `context.Context` first (ADR-0029, P-27).
 */
object FuncTypes {
    private val FUNCTION = Regex("kotlin\\.(?:Function|reflect\\.K(?:Function|(?:Mutable)?Property))(\\d+)")
    private val SUSPEND_FUNCTION = Regex("kotlin\\.coroutines\\.SuspendFunction(\\d+)")
    private val SUSPEND_REFERENCE = Regex("kotlin\\.reflect\\.KSuspendFunction(\\d+)")

    /** True for `kotlin.FunctionN` / `kotlin.reflect.KFunctionN` / `KPropertyN`, the owners of the `invoke` that a call `f(x)` resolves to. */
    fun isFunctionClass(fq: String?): Boolean = fq != null && (FUNCTION.matches(fq) || SUSPEND_FUNCTION.matches(fq))

    /** True for `kotlin.coroutines.SuspendFunctionN`, the type of a `suspend` lambda or parameter and the owner of its suspend `invoke` (P-27). */
    fun isSuspendClass(fq: String?): Boolean = fq != null && SUSPEND_FUNCTION.matches(fq)

    /** True for a callable reference to a suspend function, `kotlin.reflect.KSuspendFunctionN`: no Go form (P-27). */
    fun isSuspendReference(type: IrType): Boolean = type is IrSimpleType && SUSPEND_REFERENCE.matches(type.classFqName?.asString() ?: "")

    /** True for a `suspend` function type, nullable or not. */
    fun isSuspendType(type: IrType): Boolean = type is IrSimpleType && SUSPEND_FUNCTION.matches(type.classFqName?.asString() ?: "")

    /** True for a function type, nullable or not: `(() -> Unit)?` is the same nilable Go `func` (Q47, ADR-0021). */
    fun isFunctionType(type: IrType): Boolean = type is IrSimpleType && (type.classFqName?.asString() ?: "").let { FUNCTION.matches(it) || SUSPEND_FUNCTION.matches(it) }

    /** True for a function type that is not a `suspend` one (the types whose Go signature is the parameters alone). */
    fun isPlainFunctionType(type: IrType): Boolean = isFunctionType(type) && !isSuspendType(type)

    /** Null when [type] is not a function type (nullable ones are the same nilable Go `func`) or one of its parts has no Go mapping ([mapper] decides). */
    fun map(type: IrType, mapper: (IrType) -> GoType?): GoType? {
        if (type !is IrSimpleType) return null
        val fq = type.classFqName?.asString() ?: return null
        val suspend = SUSPEND_FUNCTION.matchEntire(fq)
        val m = if (suspend != null) null else FUNCTION.matchEntire(fq) ?: return null
        val n = (suspend ?: m!!).groupValues.last().toInt()
        if (type.arguments.size != n + 1) return null
        val parts = type.arguments.map { (it as? IrTypeProjection)?.type ?: return null }
        val params = (if (suspend != null) listOf(Param(null, TypeMapper.contextType())) else emptyList()) + parts.take(n).map { Param(null, if (TypeMapper.isNoResult(it)) GoType.Struct() else mapper(it) ?: return null) }
        val ret = parts.last()
        val results = if (isUnit(ret) || TypeMapper.isNothing(ret)) emptyList() else listOf(Param(null, mapper(ret) ?: return null))
        return GoType.Func(Signature(params, results))
    }

    private fun isUnit(t: IrType): Boolean = t is IrSimpleType && !t.isMarkedNullable() && t.classFqName?.asString() == "kotlin.Unit"
}
