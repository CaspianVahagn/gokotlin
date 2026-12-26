package gokotlin.frontend

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** `:stdlib:checkStdlib`: the stdlib sources alone analyse and convert to IR with zero errors. */
class StdlibCheckTest {
    @Test
    fun `stdlib alone analyses without errors`() {
        val r = FrontendBridge.analyze(emptyList(), FrontendOptions(checkStdlib = true))
        assertTrue(r is FrontendResult.Success, (r as? FrontendResult.Failure)?.diagnostics?.joinToString("\n").orEmpty())
        assertTrue((r as FrontendResult.Success).userFiles.isEmpty())
    }

    @Test
    fun `stdlib resources are present and complete`() {
        val paths = StdlibSources.paths()
        assertTrue("kotlin/Any.kt" in paths && "gokotlin/Intrinsics.kt" in paths, paths.toString())
    }

    @Test
    fun `stdlib has no IntrinsicConstEvaluation`() {
        assertTrue(StdlibSources.intrinsicConstEvaluationUses(StdlibSources.files()).isEmpty())
    }

    @Test
    fun `tripwire flags IntrinsicConstEvaluation with position`() {
        val bad = TextSourceFile("<stdlib>/kotlin/Bad.kt", "package kotlin\n\n@kotlin.internal.IntrinsicConstEvaluation\npublic fun f() {}\n")
        val d = StdlibSources.intrinsicConstEvaluationUses(listOf(bad)).single()
        assertTrue(d.render().startsWith("<stdlib>/kotlin/Bad.kt:3:1: error: "), d.render())
    }
}
