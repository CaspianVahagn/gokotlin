package gokotlin.frontend

import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters2
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.name.StandardClassIds

/**
 * P-507: `class I : Sink<Int> { override fun put(vararg xs: Int): Int }` of `interface Sink<T> { fun put(vararg xs: T): Int }` overrides nothing in Kotlin: the `vararg` of a
 * primitive is an `IntArray`, that of a type parameter an `Array<out T>`, also for `T = Int`. Kotlin's message shows the two members with the same text
 * (`fun put(vararg xs: Int): Int`), so it gets the difference and the way out added.
 */
internal object VarargOverride {
    /** Kotlin's message of [d] with the reason added, or null for any other diagnostic. */
    fun render(d: KtDiagnostic): String? {
        if (d.factory != FirErrors.NOTHING_TO_OVERRIDE || d !is KtDiagnosticWithParameters2<*, *>) return null
        val own = d.a as? FirNamedFunctionSymbol ?: return null
        for (inherited in (d.b as? Collection<*>).orEmpty().filterIsInstance<FirNamedFunctionSymbol>()) {
            if (own.valueParameterSymbols.size != inherited.valueParameterSymbols.size) continue
            for ((a, b) in own.valueParameterSymbols.zip(inherited.valueParameterSymbols)) {
                if (!a.isVararg || !b.isVararg) continue
                val primitive = a.resolvedReturnType.classId?.shortClassName?.takeIf { it != StandardClassIds.Array.shortClassName } ?: continue
                if (b.resolvedReturnType.classId != StandardClassIds.Array) continue
                val element = primitive.asString().removeSuffix("Array")
                return d.renderMessage() + "\nThe `vararg ${a.name}: $element` has the type `$primitive`, the inherited `vararg` of the type parameter `Array<out $element>`, also where the type argument is `$element`. " +
                    "Use `$element?` as the type argument and `vararg ${a.name}: $element?`, or declare the parameter of the supertype as `vararg ${b.name}: $element`."
            }
        }
        return null
    }
}
