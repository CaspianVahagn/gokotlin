package gokotlin.frontend

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/** P-422 (Q1048): `kotlin.jvm.*` is a default import, as in Kotlin/JVM; the `kotlin.JvmInline` alias of P-411 is gone. */
class JvmDefaultImportTest {
    @TempDir
    lateinit var dir: Path

    private fun errors(source: String): List<String> {
        val f = dir.resolve("a.kt").also { it.writeText(source) }
        return FrontendBridge.analyze(listOf(f), FrontendOptions(root = dir)).diagnostics
            .filter { it.file == "a.kt" && it.severity == Severity.ERROR }
            .map { "${it.line}:${it.col} ${it.id}" }
    }

    @Test
    fun `the kotlin jvm annotations resolve without an import`() {
        assertEquals(emptyList<String>(), errors("@JvmInline value class V(val v: Int)\nobject O { @JvmStatic fun f() = 1 }\n@JvmName(\"g\") fun h() = 2\n@JvmOverloads fun k(a: Int = 1) = a\nclass C { @JvmField val x = 3 }\n"))
    }

    @Test
    fun `the qualified name of the kotlin package alias does not resolve`() {
        assertEquals(listOf("1:9 UNRESOLVED_REFERENCE"), errors("@kotlin.JvmInline value class V(val v: Int)\n"))
    }

    @Test
    fun `the qualified kotlin jvm name resolves`() {
        assertEquals(emptyList<String>(), errors("@kotlin.jvm.JvmInline value class V(val v: Int)\n"))
    }
}
