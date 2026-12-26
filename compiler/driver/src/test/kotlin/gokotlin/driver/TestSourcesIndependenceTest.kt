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

    private fun generated(dir: Path, withTests: Boolean, main: String = this.main, test: String = this.test): Map<String, String> {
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

    // P-681: the receiver letters and a type parameter of the main code are top-level names of the test
    @Test
    fun `a top-level name of a test renames no receiver or type parameter of the main code`(@TempDir dir: Path) {
        val main = """
            open class Convex(val n: Int) {
                open fun hit(x: Int): Int = n + x
                override fun toString(): String = "Convex " + n
            }

            class Box<T>(val t: T) {
                fun get(): T = t
            }

            fun main() {
                println(Convex(1).hit(2))
                println(Box(3).get())
            }
        """.trimIndent() + "\n"
        val test = """
            private val c = 1
            private val b = 2
            private val T = 3

            private class Cube : Convex(c) {
                override fun hit(x: Int): Int = super.hit(x) + b + T
            }

            private fun cube(): Int = Cube().hit(c)
        """.trimIndent() + "\n"
        val build = generated(dir.resolve("build"), withTests = false, main = main, test = test)
        val tested = generated(dir.resolve("test"), withTests = true, main = main, test = test)
        for ((name, text) in build) assertEquals(text, tested[name], "$name differs between the two modes")
        assertTrue(build.values.any { "func (c *ConvexBase) Hit(" in it && "func (b *Box[T]) Get()" in it }, build.toString())
    }
}
