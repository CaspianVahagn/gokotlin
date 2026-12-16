package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** P-336: the Go of a main source file does not depend on the test sources: `gokt test` and `gokt build` give the same main files. */
class TestSourcesIndependenceTest {
    private val main = """
        fun shout(s: String): String {
            val strings = s.uppercase()
            val result = strings + "!"
            return result
        }

        fun main() {
            println(shout("a"))
        }
    """.trimIndent() + "\n"

    // top-level names of a test that are the names of Go packages that the main file imports or of a local of it
    private val test = """
        private fun strings(): Int = 1
        private fun result(): Int = 2
        private fun fmt(): Int = 3
    """.trimIndent() + "\n"

    private fun generated(dir: Path, withTests: Boolean): Map<String, String> {
        val src = Files.createDirectories(dir.resolve("src"))
        val m = Files.writeString(src.resolve("m.kt"), main)
        val t = Files.writeString(src.resolve("t.kt"), test)
        val out = Files.createDirectories(dir.resolve("out"))
        val r = if (withTests) Driver.compile(listOf(m, t), out, dir, testSources = setOf(t)) else Driver.compile(listOf(m), out, dir)
        assertEquals(0, r.exitCode, r.diagnostics.toString())
        return Files.list(out).use { files -> files.filter { it.fileName.toString().endsWith(".go") }.sorted().toList().associate { it.fileName.toString() to Files.readString(it) } }
    }

    @Test
    fun `a main file has the same Go under gokt test and gokt build`(@TempDir dir: Path) {
        val build = generated(dir.resolve("build"), withTests = false)
        val test = generated(dir.resolve("test"), withTests = true)
        assertTrue(build.isNotEmpty(), build.toString())
        for ((name, text) in build) assertEquals(text, test[name], "$name differs between the two modes")
        val main = build.values.first { "func Shout" in it }
        assertFalse(Regex("""strings\d""").containsMatchIn(main), main)
        // the test's own functions yield to the packages, in the test file only
        assertTrue(test.any { (n, t) -> n.endsWith("_test.go") && "func strings_()" in t }, test.toString())
    }
}
