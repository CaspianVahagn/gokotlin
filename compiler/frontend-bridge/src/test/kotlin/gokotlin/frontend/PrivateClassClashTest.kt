package gokotlin.frontend

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/**
 * P-240 (GK-062): two classes of one name in two files of one package, one of them private, are one name in the Go package: one error per declaration after the
 * first instead of what the frontend makes of them ("it is private in file", a type mismatch against the other class, an unresolved member, a redeclaration).
 */
class PrivateClassClashTest {
    @TempDir
    lateinit var dir: Path

    /** The diagnostics of the files `name -> text` (in that order) as `file:line:col severity message`. */
    private fun diagnostics(files: Map<String, String>): List<String> {
        val paths = files.map { (name, text) -> dir.resolve(name).also { it.writeText(text.trimIndent() + "\n") } }
        return FrontendBridge.analyze(paths, FrontendOptions(root = dir)).diagnostics
            .filter { it.severity == Severity.ERROR }
            .map { "${it.file}:${it.line}:${it.col} ${it.message}" }
    }

    private fun clash(at: String, first: String, second: String, firstFile: String = "p1.kt", secondFile: String = "p2.kt") =
        "$at Go packages share one namespace: $first in $firstFile and $second in $secondFile are one name in the package; rename one of them"

    @Test
    fun `two private classes of one name are one error at the second, whatever the frontend made of them`() {
        val p1 = """
            private class Dup(val x: Int)
            fun fa() = Dup(1).x
        """
        // other members: the second file's calls were checked against the first class
        assertEquals(
            listOf(clash("p2.kt:1:1", "private class Dup", "private class Dup")),
            diagnostics(mapOf("p1.kt" to p1, "p2.kt" to """
                private class Dup(val y: String)
                fun fb() = Dup("s").y.length
            """)),
        )
        // the same members: "Cannot access 'class Dup': it is private in file"
        assertEquals(
            listOf(clash("p2.kt:1:1", "private class Dup", "private class Dup")),
            diagnostics(mapOf("p1.kt" to p1, "p2.kt" to """
                private class Dup(val x: Int)
                fun fb(): Int { val d: Dup = Dup(2); val l: List<Dup> = listOf(d); return d.x + l.size }
            """)),
        )
        // unused: a redeclaration
        assertEquals(
            listOf(clash("p2.kt:1:1", "private class Dup", "private object Dup")),
            diagnostics(mapOf("p1.kt" to "private class Dup(val x: Int)\nfun main() {}", "p2.kt" to "private object Dup")),
        )
    }

    @Test
    fun `a public and a private class clash too, three files name the first one, and other errors stay`() {
        assertEquals(
            listOf(
                "p2.kt:3:12 Initializer type mismatch: expected 'Int', actual 'String'.",
                clash("p2.kt:4:1", "class Dup", "private class Dup"),
                clash("p3.kt:1:1", "class Dup", "private typealias Dup", secondFile = "p3.kt"),
            ),
            diagnostics(mapOf(
                "p1.kt" to "class Dup(val x: Int)\nfun fa() = Dup(1).x",
                "p2.kt" to "fun fb() = Dup(\"s\").y\n\nval z: Int = \"no\"\nprivate class Dup(val y: String)",
                "p3.kt" to "private typealias Dup = String",
            )),
        )
    }

    @Test
    fun `private classes of one name in two packages, or nested ones, do not clash`() {
        assertEquals(
            listOf<String>(),
            diagnostics(mapOf(
                "p1.kt" to "package a\nprivate class Dup(val x: Int)\nclass Outer { private class Inner }\nfun fa() = Dup(1).x",
                "p2.kt" to "package b\nprivate class Dup(val y: String)\nclass Other { private class Inner }\nfun fb() = Dup(\"s\").y",
            )),
        )
    }
}
