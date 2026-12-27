package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** P-693: what the `toString` of a class in one file does decides about the templates of every other one ([gokotlin.backend.lower.MemberEffects]). The goldens `template_text_order_*` have the forms. */
class TextOrderTest {
    private val main = "Main.kt" to "interface Shape\n\nfun show(s: Shape, log: List<String>) = \"\$s \${if (log.size > 0) 1 else 2}\"\n\nfun main() {\n    println(show(make(mutableListOf()), listOf()))\n}\n"
    private val loud = "Loud.kt" to "class Loud(val log: MutableList<String>) {\n    override fun toString(): String {\n        log.add(\"text\")\n        return \"L\"\n    }\n}\n"
    // writes only through `Loud`, which `Any` hides: found in the second round
    private val holder = "Holder.kt" to "data class Holder(val v: Any) : Shape\n\nfun make(log: MutableList<String>): Shape = Holder(Loud(log))\n"
    private val quiet = "Holder.kt" to "data class Holder(val v: Any) : Shape\n\nfun make(log: MutableList<String>): Shape = Holder(1)\n"

    private fun mainGo(dir: Path, files: List<Pair<String, String>>): String {
        Files.createDirectories(dir)
        val sources = files.map { (name, text) -> dir.resolve(name).also { Files.writeString(it, text) } }
        val r = Driver.compile(sources, dir.resolve("gen"), dir)
        assertTrue(r.ok, r.diagnostics.joinToString("\n") + r.internalError.orEmpty())
        return Files.readString(dir.resolve("gen/Main.go"))
    }

    @Test
    fun `the class that writes may stand in any file, in any order`(@TempDir dir: Path) {
        val first = mainGo(dir.resolve("a"), listOf(main, loud, holder))
        assertTrue("_t1 := rt.ToString(s)" in first, first)
        assertEquals(first, mainGo(dir.resolve("b"), listOf(holder, loud, main)))
        assertEquals(first, mainGo(dir.resolve("c"), listOf(loud, main, holder)))
    }

    @Test
    fun `without such a class the template has no temporary for the text`(@TempDir dir: Path) {
        val go = mainGo(dir, listOf(main, quiet))
        assertFalse(":= rt.ToString(s)" in go, go)
    }
}
