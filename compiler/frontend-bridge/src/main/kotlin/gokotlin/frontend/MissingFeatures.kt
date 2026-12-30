package gokotlin.frontend

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters1
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.lexer.KtTokens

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
        if (d.factory != FirErrors.UNSUPPORTED_FEATURE || d !is KtDiagnosticWithParameters1<*>) return null
        val feature = (d.a as? Pair<*, *>)?.first as? LanguageFeature ?: return null
        return text(feature, atOperator = (d.element as? KtSourceElement)?.elementType == KtTokens.OPERATOR_KEYWORD)
    }

    /** Kotlin reports the array literal and, at the same element, the feature `CollectionLiterals`, always both: the second one says what to write. */
    fun saidTwice(d: KtDiagnostic): Boolean = d.factory == FirErrors.UNSUPPORTED_ARRAY_LITERAL_OUTSIDE_OF_ANNOTATION.errorFactory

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
