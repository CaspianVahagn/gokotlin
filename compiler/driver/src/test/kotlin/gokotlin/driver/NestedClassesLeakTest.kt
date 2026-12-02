package gokotlin.driver

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostics
import gokotlin.backend.IrToGo
import gokotlin.backend.Phases
import gokotlin.backend.lower.NestedClasses
import gokotlin.frontend.FrontendBridge
import gokotlin.frontend.FrontendOptions
import gokotlin.frontend.FrontendResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Path

/** Q190: the registry of lifted nested classes must not keep a compilation's IR alive (no strong reference from a value to an IR element). */
class NestedClassesLeakTest {
    private val repo: Path = Path.of("../..").toAbsolutePath().normalize() // test working dir is compiler/driver

    private fun compileOnce() {
        val kt = repo.resolve("tests/golden/nested_class/nested_class.kt")
        val fe = FrontendBridge.analyze(listOf(kt), FrontendOptions(root = repo))
        check(fe is FrontendResult.Success) { fe.diagnostics.joinToString { it.render() } }
        val diagnostics = GoktDiagnostics()
        Phases.run(fe.irModule, GoktContext(fe.irBuiltIns, diagnostics))
        IrToGo(diagnostics).generate(fe.userFiles)
        assertTrue(NestedClasses.liveEntries() > 0, "the case must lift a nested class")
    }

    @Test
    fun `lifted nested classes are collectable after the compilation`() {
        compileOnce()
        var left = Int.MAX_VALUE
        for (i in 0 until 20) {
            System.gc()
            left = NestedClasses.liveEntries()
            if (left == 0) break
            Thread.sleep(50)
        }
        assertEquals(0, left, "NestedClasses keeps the IR of a finished compilation alive")
    }
}
