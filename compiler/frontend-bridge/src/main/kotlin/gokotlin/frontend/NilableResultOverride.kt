package gokotlin.frontend

import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters2
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.fir.declarations.findArgumentByName
import org.jetbrains.kotlin.fir.declarations.getStringArgument
import org.jetbrains.kotlin.fir.declarations.toAnnotationClassIdSafe
import org.jetbrains.kotlin.fir.expressions.FirLiteralExpression
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.types.ConeClassLikeType
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.ConeTypeContext
import org.jetbrains.kotlin.fir.types.isNothingOrNullableNothing
import org.jetbrains.kotlin.fir.types.isSubtypeOf
import org.jetbrains.kotlin.fir.types.typeContext
import org.jetbrains.kotlin.fir.types.withArguments
import org.jetbrains.kotlin.fir.types.withNullability
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * P-315 (RW-03, ADR-0048 amendment P-315): a Kotlin member that implements a method of a Go interface may declare a checked result nullable. The stub of the
 * interface method declares the value results that ADR-0048 makes non-null (`@GoName(recv = "interface", nonNull = "0")`, the `T` of `(T, error)`, a
 * `bind.nonNull` method) as `T`, so a call through the interface is `T` and checked where Go hands the value over (`rt.NonNil`). An implementation is written
 * by Kotlin and called by Go, where `nil` is a normal answer (`jwt.Claims.GetExpirationTime` returns `(nil, nil)` for "no exp"): it may say `T?` there.
 *
 * Kotlin reports such an override as `RETURN_TYPE_MISMATCH_ON_OVERRIDE`; this drops exactly that error when the overridden member is a Go interface method
 * of a stub and the override's return type is a subtype of the stub's return type with the checked positions made nullable (one value: `T?`; several: the
 * arguments of the `Pair` / `Triple` at those positions). Any other mismatch, a position without the check and every other override error stay, and so does a return
 * type that is or holds `Nothing?` (`override fun exp() = null` infers it; the backend has no Go type for it, Kotlin's message names the type to write instead).
 * Fail-safe: an unexpected shape or an exception keeps the error.
 */
internal object NilableResultOverride {
    private val GO_NAME = ClassId.topLevel(FqName("gokotlin.GoName"))
    private val RECV = Name.identifier("recv")
    private val NON_NULL = Name.identifier("nonNull")
    private val RESULTS = Name.identifier("results")

    /** True when [d] is the return type mismatch of an override that may declare the checked results of a Go interface method nullable. */
    fun allows(d: KtDiagnostic): Boolean {
        if (d.factory != FirErrors.RETURN_TYPE_MISMATCH_ON_OVERRIDE) return false
        val p = d as? KtDiagnosticWithParameters2<*, *> ?: return false
        val overriding = p.a as? FirNamedFunctionSymbol ?: return false
        val overridden = p.b as? FirNamedFunctionSymbol ?: return false
        return runCatching { allowed(overriding, overridden) }.getOrDefault(false)
    }

    private fun allowed(overriding: FirNamedFunctionSymbol, overridden: FirNamedFunctionSymbol): Boolean {
        val session = overridden.moduleData.session
        val annotation = overridden.resolvedAnnotationsWithArguments.firstOrNull { it.toAnnotationClassIdSafe(session) == GO_NAME } ?: return false
        if (annotation.getStringArgument(RECV) != "interface") return false
        val checked = annotation.getStringArgument(NON_NULL).orEmpty().split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
        if (checked.isEmpty()) return false
        val results = ((annotation.findArgumentByName(RESULTS, returnFirstWhenNotFound = false) as? FirLiteralExpression)?.value as? Number)?.toInt() ?: return false
        val relaxed = relaxed(overridden.resolvedReturnType, results, checked, session.typeContext) ?: return false
        val own = overriding.resolvedReturnType
        return !holdsNothing(own) && own.isSubtypeOf(relaxed, overriding.moduleData.session)
    }

    private fun holdsNothing(t: ConeKotlinType): Boolean =
        t.isNothingOrNullableNothing || ((t as? ConeClassLikeType)?.typeArguments?.any { a -> a is ConeKotlinType && holdsNothing(a) } == true)

    /** [base] (the stub's return type) with the value results [checked] made nullable; null when the shape is not one value or a `Pair` / `Triple` of [results] values. */
    private fun relaxed(base: ConeKotlinType, results: Int, checked: Set<Int>, ctx: ConeTypeContext): ConeKotlinType? {
        if (base !is ConeClassLikeType) return null
        return when (results) {
            1 -> if (0 in checked) base.withNullability(true, ctx) else null
            2, 3 -> {
                val args = base.typeArguments
                if (args.size != results) return null
                base.withArguments(Array(args.size) { i -> args[i].let { a -> if (i in checked && a is ConeKotlinType) a.withNullability(true, ctx) else a } })
            }
            else -> null
        }
    }
}
