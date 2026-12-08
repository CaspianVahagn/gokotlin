package gokotlin.driver

import gokotlin.frontend.ExtSources
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** `:stdlib:checkStdlibExt` (P-98, ADR-0038): every extension analyses with the stubs of its Go packages, and is all-inline. */
class StdlibExtCheckTest {
    private val repo: Path = Path.of("../..").toAbsolutePath().normalize() // test working dir is compiler/driver
    private val bindings = GoBindings(repo.resolve("bind"), repo.resolve("build/test-bindings"))

    @Test
    fun `the extensions are packaged and name their Go packages`() {
        assertTrue("http" in ExtSources.names() && "concurrent" in ExtSources.names(), ExtSources.names().toString())
        for (s in ExtSources.sources()) assertTrue(s.goPackages.isNotEmpty(), "${s.path} has no '// gokt-ext-go:' header")
    }

    @Test
    fun `every declaration of an extension is inline`() {
        for (s in ExtSources.sources()) assertEquals(emptyList<String>(), ExtSources.notInline(s.text), s.path)
    }

    @Test
    fun `the all-inline rule flags a plain function, a class and an object`() {
        val bad = "package gokotlin.x\n\nimport a.b\n\ninline fun ok() {}\nfun plain() {}\nclass C\nobject O\n\n/** doc\n * fun fake() */\ninline val Int.v: Int get() = this\nval p = 1\n"
        assertEquals(listOf("6: fun plain() {}", "7: class C", "8: object O", "13: val p = 1"), ExtSources.notInline(bad))
    }

    @Test
    fun `the all-inline rule lets an external stub declaration through (P-99)`() {
        val text = "package gokotlin.x\n\n@GoName(name = \"Background\", pkg = \"context\", results = 1)\nexternal fun background(): Context\n\n@GoName(name = \"G\", pkg = \"p\")\nexternal class G {\n    fun go()\n}\nclass Plain\n"
        assertEquals(listOf("10: class Plain"), ExtSources.notInline(text))
    }

    @Test
    fun `every extension analyses with the stubs of its Go packages`(@TempDir dir: Path) {
        for (name in ExtSources.names()) {
            val kt = dir.resolve("use_$name.kt")
            Files.writeString(kt, "import gokotlin.$name.*\n\nfun main() {}\n")
            val stubs = bindings.stubsFor("ext_$name", listOf(kt))
            assertTrue(stubs.any { it.toString().contains("gokotlin-ext") }, stubs.toString())
            val r = Driver.compile(listOf(kt), dir.resolve("out_$name"), dir, stubs = stubs)
            assertTrue(r.ok, r.diagnostics.joinToString("\n") + (r.internalError ?: ""))
            // P-124: a program that imports an extension prints no warning from the shipped source (the stubs are the input, not the user's code)
            assertEquals(emptyList<String>(), extWarnings(r.diagnostics), "warnings in the shipped extension '$name'")
        }
    }

    @Test
    fun `a warning located in an extension file is found, one in a user file is not`() {
        val diagnostics = listOf(
            "/w/build/gokt/bindings/gokotlin-ext/http/Http.kt:42:28: warning: Unnecessary non-null assertion (!!) on a non-null receiver of type 'ServeMux'.",
            "src/main/kotlin/Main.kt:125:27: warning: Unnecessary non-null assertion (!!) on a non-null receiver of type 'Decoder'.",
            "/w/build/gokt/bindings/gokotlin-ext/http/Http.kt:3:1: error: not a warning",
        )
        assertEquals(listOf(diagnostics[0]), extWarnings(diagnostics))
    }

    /** The warnings of [diagnostics] whose file is a shipped extension source (`<bindings>/gokotlin-ext/<name>/<File>.kt`). */
    private fun extWarnings(diagnostics: List<String>): List<String> = diagnostics.filter { EXT_WARNING.containsMatchIn(it) }

    private companion object {
        val EXT_WARNING = Regex("""gokotlin-ext/\S+\.kt:\d+:\d+: warning: """)
    }
}
