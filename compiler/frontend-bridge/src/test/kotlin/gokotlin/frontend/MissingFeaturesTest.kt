package gokotlin.frontend

import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrorsDefaultMessages
import org.jetbrains.kotlin.fir.analysis.diagnostics.wasm.FirWasmErrorsDefaultMessages
import org.jetbrains.kotlin.fir.analysis.diagnostics.web.common.FirWebCommonErrorsDefaultMessages
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/** P-805: no message names a compiler argument. The usual positions and the texts are in the goldens `missing_features_unsupported` and `data_class_copy_warning`. */
class MissingFeaturesTest {
    @TempDir
    lateinit var dir: Path

    /** An argument of kotlinc in a message: `-Xname`, `-XXLanguage`, `-jvm-target`. */
    private val argument = Regex("""(?<![\w-])-[A-Za-z][\w-]+""")

    private fun analyse(code: String): List<Diagnostic> =
        FrontendBridge.analyze(listOf(dir.resolve("f.kt").also { it.writeText(code) }), FrontendOptions(root = dir)).diagnostics

    @Test
    fun `the message of no language feature names an argument`() {
        for (f in LanguageFeature.entries) for (atOperator in listOf(false, true)) {
            val text = MissingFeatures.text(f, atOperator)
            assertEquals(null, argument.find(text)?.value, "$f: $text")
        }
    }

    /**
     * All messages of Kotlin that name an argument. A new name here after an upgrade needs a text of ours ([MissingFeatures]), or the reason why it cannot be reported.
     */
    @Test
    fun `Kotlin's messages that name an argument are known`() {
        val maps = listOf(FirErrorsDefaultMessages.MAP, FirWebCommonErrorsDefaultMessages.MAP, FirWasmErrorsDefaultMessages.MAP)
        val naming = maps.flatMap { m -> m.factories.filter { argument.containsMatchIn(m[it]!!.message) }.map { it.name } }.toSortedSet()
        val rendered = setOf("CALLABLE_REFERENCE_TO_CONTEXTUAL_DECLARATION", "DATA_CLASS_COPY_VISIBILITY_WILL_BE_CHANGED_WARNING")
        val neverReported = setOf(
            "DATA_CLASS_COPY_VISIBILITY_WILL_BE_CHANGED_ERROR", // needs the feature ErrorAboutDataClassCopyVisibilityChange, which no version has
            "ANNOTATION_WILL_BE_APPLIED_ALSO_TO_PROPERTY_OR_FIELD", // only without PropertyParamAnnotationDefaultTargetMode, on since 2.4
            "IGNORABILITY_ANNOTATIONS_WITH_CHECKER_DISABLED", // only without ReturnValueCheckerIsStable, on since 2.5
            "UNSUPPORTED_CONTEXTUAL_DECLARATION_CALL", // only without ContextParameters, on since 2.4
            "EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING", // only with MultiPlatformProjects, which gokt does not turn on
        )
        assertEquals((rendered + neverReported).toSortedSet(), naming)
    }

    @Test
    fun `a feature that is off has one message, with what to write`() {
        val found = analyse("class A { companion { fun make() = 1 } }\nfun f() = println([1, 2])\n").map { "${it.line}:${it.col} ${it.message}" }
        assertEquals(listOf("1:11 " + MissingFeatures.text(LanguageFeature.CompanionBlocks), "2:19 " + MissingFeatures.text(LanguageFeature.CollectionLiterals)), found)
    }

    /** The checker of companion extensions is of the kind `Platform`: it runs here only because of the ambiguity (P-507). */
    @Test
    fun `companion extensions name the companion object`() {
        val found = analyse("class A\ncompanion fun A.make() = 1\nfun amb(a: Int, b: Any) { }\nfun amb(a: Any, b: Int) { }\nfun main() { amb(1, 2) }\n")
        assertEquals(MissingFeatures.text(LanguageFeature.CompanionExtensions), found.single { it.id == "UNSUPPORTED_FEATURE" }.message)
    }

    @Test
    fun `what the opt-in messages recommend is accepted`() {
        val api = "@RequiresOptIn annotation class X\n@X fun api() = 1\ninterface I { @X fun g() }\n"
        assertEquals(listOf("This declaration needs opt-in. Its usage must be marked with '@X' or '@OptIn(X::class)'"), analyse(api + "fun f() = api()\n").map { it.message })
        assertEquals("OPT_IN_OVERRIDE_ERROR", analyse(api + "class C : I { override fun g() { } }\n").single().id)
        assertEquals(emptyList<Diagnostic>(), analyse(api + "@X fun f() = api()\n@OptIn(X::class) fun g() = api()\nclass C : I { @X override fun g() { } }\n@OptIn(X::class) class D : I { override fun g() { } }\n"))
    }

    @Test
    fun `the copy of a data class with a private constructor can be accepted`() {
        val data = "data class P private constructor(val x: Int) { companion object { fun of(x: Int) = P(x) } }\n"
        val warning = analyse(data).single()
        assertEquals(Severity.WARNING to "DATA_CLASS_COPY_VISIBILITY_WILL_BE_CHANGED_WARNING", warning.severity to warning.id)
        assertEquals(null, argument.find(warning.message)?.value)
        assertEquals(emptyList<Diagnostic>(), analyse("@Suppress(\"DATA_CLASS_COPY_VISIBILITY_WILL_BE_CHANGED_WARNING\")\n$data"))
        for (annotation in listOf("@ConsistentCopyVisibility", "@ExposedCopyVisibility")) assertEquals(emptyList<Diagnostic>(), analyse("$annotation\n$data")) // P-872
    }
}
