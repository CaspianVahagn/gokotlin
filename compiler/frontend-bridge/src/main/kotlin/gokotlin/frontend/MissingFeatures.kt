package gokotlin.frontend

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters1
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters2
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters3
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.SpecialNames
import java.util.Collections
import java.util.IdentityHashMap

/**
 * P-805: what Kotlin says about a language feature that is off names the compiler argument that turns it on (`-Xcollection-literals`) or the language version that has it.
 * A build with `gokt` has neither, so the message says how to write it instead. One text per feature; a feature without one is "not available", never a flag.
 *
 * The other messages of Kotlin that name an argument and can be reported here are the one of [ContextualReferences] and [FirErrors.DATA_CLASS_COPY_VISIBILITY_WILL_BE_CHANGED].
 * `MissingFeaturesTest` looks through all of them, so that an upgrade of Kotlin cannot bring a new one unseen.
 */
internal object MissingFeatures {
    fun render(d: KtDiagnostic): String? {
        if (d.factory == FirErrors.DATA_CLASS_COPY_VISIBILITY_WILL_BE_CHANGED.warningFactory) return DATA_CLASS_COPY
        if (d.factory != FirErrors.UNSUPPORTED_FEATURE) return null
        val feature = featureOf(d) ?: return null
        return text(feature, atOperator = ((d as KtDiagnosticWithParameters1<*>).element as? KtSourceElement)?.elementType == KtTokens.OPERATOR_KEYWORD)
    }

    /** Kotlin reports the array literal and, at the same element, the feature `CollectionLiterals`, always both: the second one says what to write. */
    fun saidTwice(d: KtDiagnostic): Boolean = d.factory == FirErrors.UNSUPPORTED_ARRAY_LITERAL_OUTSIDE_OF_ANNOTATION.errorFactory

    /**
     * P-870: what Kotlin reports next to the feature `RichErrors` for each `error class E`: its superclass `kotlin.RichError`, which no stdlib has, is missing, and at the same place
     * the constructor of it is unresolved. Both say nothing that the error of the feature, which is always there, does not.
     */
    fun consequences(all: List<KtDiagnostic>): Set<KtDiagnostic> {
        val missing = all.filter { it.factory == FirErrors.MISSING_DEPENDENCY_SUPERCLASS && it is KtDiagnosticWithParameters2<*, *> && it.a == RICH_ERROR }
        if (missing.isEmpty() || all.none { it.factory == FirErrors.UNSUPPORTED_FEATURE && featureOf(it) == LanguageFeature.RichErrors }) return emptySet()
        val places = missing.mapTo(HashSet()) { it.firstRange.startOffset } // lookups only
        val result: MutableSet<KtDiagnostic> = Collections.newSetFromMap(IdentityHashMap())
        result += missing
        all.filterTo(result) { it.factory == FirErrors.UNRESOLVED_REFERENCE && it is KtDiagnosticWithParameters3<*, *, *> && it.a == SpecialNames.INIT.asString() && it.firstRange.startOffset in places }
        return result
    }

    private val RICH_ERROR = FqName("kotlin.RichError")

    private fun featureOf(d: KtDiagnostic): LanguageFeature? = ((d as? KtDiagnosticWithParameters1<*>)?.a as? Pair<*, *>)?.first as? LanguageFeature

    /** [atOperator]: the error is at the `operator` of a function `of`, the declaration side of the collection literals. */
    fun text(feature: LanguageFeature, atOperator: Boolean = false): String = when (feature) {
        LanguageFeature.CollectionLiterals ->
            if (atOperator) "an 'operator fun of' is for collection literals, which are not available in gokt; remove 'operator' and call the function by its name"
            else "collection literals are not available in gokt; call the function that makes the collection: listOf(1, 2), mutableListOf(1, 2), setOf(1, 2), arrayOf(1, 2)"
        LanguageFeature.CompanionBlocks -> "companion blocks are not available in gokt; declare the members in a companion object: companion object { ... }"
        LanguageFeature.CompanionExtensions -> "companion extensions are not available in gokt; declare the function or property in the companion object of the class, or at top level without a receiver"
        LanguageFeature.ExplicitContextArguments -> "a context argument cannot be passed by name in gokt; put the value in scope around the call: context(value) { ... }"
        LanguageFeature.EnableNameBasedDestructuringShortForm ->
            "a destructuring by name needs 'val' or 'var' in front of each name, inside the parentheses: (val a = first, val b = second) = pair"
        LanguageFeature.LocalTypeAliases -> "a type alias inside a function is not available in gokt; declare it at the top level of the file or in a class"
        LanguageFeature.RichErrors -> "error classes and types such as Int | NotFound are not available in gokt; return a nullable type or a sealed interface, or throw an exception"
        else -> "the feature \"${feature.presentableName}\" is not available in gokt"
    }

    /** The annotations that Kotlin recommends besides the flag are not in the stdlib of gokt. */
    private const val DATA_CLASS_COPY = "the primary constructor of this data class is not public, but its 'copy()' is: other code can make any instance with it. " +
        "A later version of Kotlin gives 'copy()' the visibility of the constructor (https://youtrack.jetbrains.com/issue/KT-11914). Make the constructor public or the class no data class; " +
        "to keep both, write @Suppress(\"DATA_CLASS_COPY_VISIBILITY_WILL_BE_CHANGED_WARNING\") in front of the class"
}
