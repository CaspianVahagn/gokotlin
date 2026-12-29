package gokotlin.frontend

import org.jetbrains.kotlin.KtInMemoryTextSourceFile
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.config.LanguageVersionSettingsImpl
import org.jetbrains.kotlin.diagnostics.DiagnosticContext
import org.jetbrains.kotlin.diagnostics.FallbackDiagnostics
import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.impl.DiagnosticsCollectorImpl
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** P-514: a diagnostic that the frontend reports on an element without a source names its file, and is an error like any other. */
class DiagnosticWithoutSourceTest {
    private class In(override val containingFile: KtInMemoryTextSourceFile?) : DiagnosticContext {
        override val languageVersionSettings: LanguageVersionSettings get() = LanguageVersionSettingsImpl.DEFAULT
        override fun isDiagnosticSuppressed(diagnostic: KtDiagnostic): Boolean = false
    }

    private fun shown(file: KtInMemoryTextSourceFile?): String {
        val c = DiagnosticsCollectorImpl()
        c.report(FallbackDiagnostics.FALLBACK_ERROR.create("Broken.", null, In(file)), In(file))
        return Pipeline.collect(c, FrontendOptions(), emptyList()).single().render().substringBefore('\n')
    }

    @Test
    fun `it names the file of its context`() {
        assertEquals("a.kt: error: Broken.", shown(KtInMemoryTextSourceFile("a.kt", "a.kt", "fun main() {}\n")))
        assertEquals("error: Broken.", shown(null))
    }
}
