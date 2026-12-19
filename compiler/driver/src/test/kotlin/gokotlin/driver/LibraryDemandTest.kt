package gokotlin.driver

import gokotlin.backend.LibraryDemand
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.TreeSet

/**
 * P-198c (ADR-0045 B', rule 2): the demand of a program compiled against library headers ([CompileResult.demands]): which helpers, keyed by the names the header
 * records, by library; deterministic; a demanded helper the header does not name is an error, never a name the program makes up (Q906).
 */
class LibraryDemandTest {
    @TempDir
    lateinit var dir: Path

    private val lib = """
        package lib

        data class Point(val x: Int, val y: Int)

        class Box<T : Any>(val v: T)

        // star-projected in the library and in the program (P-391): the program demands the erased interface
        fun size(b: Box<*>): String = b.v.toString()

        @Suppress("NOTHING_TO_INLINE")
        inline fun twice(x: Int): Int = x * 2

        private fun prefix() = ">"

        fun label(s: String, mark: String = prefix()): String = mark + s

        class Greeter(val name: String) {
            fun greet(punct: String = prefix()): String = "hi " + name + punct
        }
    """.trimIndent() + "\n"

    private val other = """
        package other

        data class Tag(val name: String)
    """.trimIndent() + "\n"

    private val app = """
        package app

        import lib.Box
        import lib.Greeter
        import lib.Point
        import lib.label
        import lib.twice
        import other.Tag

        fun boxed(x: Any): Boolean = x is Box<*>

        fun main() {
            val m = mapOf(Point(1, 2) to "a")
            val s = setOf(Tag("t"))
            val f = ::twice
            println(m.getValue(Point(1, 2)) + s.size + f(3) + label("x") + Greeter("bob").greet() + boxed(Box(1)))
        }
    """.trimIndent() + "\n"

    private fun targets(out: Path): (String) -> PackageTarget = { k ->
        if (k == "app") PackageTarget("demo", "main", out) else PackageTarget("demo/" + k.replace('.', '/'), k.substringAfterLast('.'), out.resolve(k.replace('.', '/')))
    }

    /** Writes the sources, compiles them together with a header request for the libraries, and returns the program file and the header of each library source. */
    private fun headers(): Pair<Path, Map<String, Path>> {
        val src = dir.resolve("src")
        Files.createDirectories(src)
        val libKt = Files.writeString(src.resolve("Lib.kt"), lib)
        val otherKt = Files.writeString(src.resolve("Other.kt"), other)
        val appKt = Files.writeString(src.resolve("App.kt"), app)
        val r = Driver.compile(listOf(libKt, otherKt, appKt), dir.resolve("a"), src, packages = targets(dir.resolve("a")), header = HeaderRequest(listOf(libKt, otherKt), src, dir.resolve("header")))
        assertTrue(r.ok, r.diagnostics.joinToString("\n") + r.internalError.orEmpty())
        assertTrue(r.demands.isEmpty(), "a compile of the sources has no demand")
        return appKt to r.headerFiles.associateBy { it.fileName.toString().removeSuffix(".kt") }
    }

    private fun compileAgainst(program: Path, headers: Map<Path, String>, out: String = "h"): CompileResult =
        Driver.compile(listOf(program), dir.resolve(out), program.parent, packages = targets(dir.resolve(out)), libraryHeaders = headers)

    @Test
    fun `the demand of a program, by library, keyed by the names the header records`() {
        val (program, h) = headers()
        val r = compileAgainst(program, mapOf(h.getValue("Lib") to "lib", h.getValue("Other") to "other"))
        assertTrue(r.ok, r.diagnostics.joinToString("\n") + r.internalError.orEmpty())
        assertEquals(listOf("lib", "other"), r.demands.keys.toList())
        assertEquals(
            LibraryDemand(
                keyStructs = TreeSet(listOf("lib.Point")),
                erasedInterfaces = TreeSet(listOf("lib.Box")),
                inlineReferences = TreeSet(listOf("lib.Twice")),
                defaultHelpers = TreeSet(listOf("lib.Greeter_Greet.punct", "lib.Label.mark")),
            ),
            r.demands.getValue("lib"),
        )
        assertEquals(LibraryDemand(keyStructs = TreeSet(listOf("other.Tag"))), r.demands.getValue("other"))
        // no Go for the headers
        assertEquals(listOf("App.go"), r.files.map { it.fileName.toString() })
    }

    @Test
    fun `the demand is deterministic and one library's headers give one demand`() {
        val (program, h) = headers()
        val first = compileAgainst(program, mapOf(h.getValue("Lib") to "deps", h.getValue("Other") to "deps"), "h1")
        val second = compileAgainst(program, mapOf(h.getValue("Other") to "deps", h.getValue("Lib") to "deps"), "h2")
        assertTrue(first.ok && second.ok, (first.diagnostics + second.diagnostics).joinToString("\n"))
        assertEquals(listOf("deps"), first.demands.keys.toList())
        assertEquals(first.demands, second.demands)
        assertEquals(TreeSet(listOf("lib.Point", "other.Tag")), first.demands.getValue("deps").keyStructs)
        assertEquals(Files.readString(first.files.single()), Files.readString(second.files.single()))
    }

    @Test
    fun `plus merges two demands`() {
        val a = LibraryDemand(keyStructs = TreeSet(listOf("lib.B")), defaultHelpers = TreeSet(listOf("lib.F.x")))
        val b = LibraryDemand(keyStructs = TreeSet(listOf("lib.A", "lib.B")), inlineReferences = TreeSet(listOf("lib.G")))
        val sum = a + b
        assertEquals(listOf("lib.A", "lib.B"), sum.keyStructs.toList())
        assertEquals(listOf("lib.G"), sum.inlineReferences.toList())
        assertEquals(listOf("lib.F.x"), sum.defaultHelpers.toList())
        assertTrue(LibraryDemand().isEmpty)
        assertFalse(sum.isEmpty)
    }

    @Test
    fun `a demanded helper the header does not name is an error with the demand still reported`() {
        val (program, h) = headers()
        // a header written by a compile that did not need the key struct, the erased interface and the default helper (Q906): the program must not name them itself
        val libHeader = h.getValue("Lib")
        val text = Files.readString(libHeader)
        val cut = text.replace(Regex(""", "key=[A-Za-z]+""""), "").replace(Regex(""", "erased=[A-Za-z]+""""), "").replace(Regex(""", "default\.mark=[A-Za-z_0-9]+""""), "")
        assertTrue(cut != text, "the header has a key and a default role to cut:\n$text")
        Files.writeString(libHeader, cut)
        val r = compileAgainst(program, mapOf(libHeader to "lib", h.getValue("Other") to "other"))
        assertFalse(r.ok)
        val errors = r.diagnostics.filter { "error:" in it }
        assertEquals(3, errors.size, r.diagnostics.joinToString("\n"))
        assertTrue(errors.any { "Lib.kt" in it && "no key struct for `Point` (role `key`)" in it }, errors.joinToString("\n"))
        assertTrue(errors.any { "Lib.kt" in it && "no erased interface for `Box` (role `erased`)" in it }, errors.joinToString("\n"))
        assertTrue(errors.any { "App.kt:" in it && "no helper for the default of `mark` of `label` (role `default.mark`)" in it }, errors.joinToString("\n"))
        assertTrue("lib.Point" in r.demands.getValue("lib").keyStructs)
        assertTrue("lib.Box" in r.demands.getValue("lib").erasedInterfaces)
        assertTrue("lib.Label.mark" in r.demands.getValue("lib").defaultHelpers)
    }

    @Test
    fun `headers need a package map and must be headers`() {
        val (program, h) = headers()
        val noPackages = Driver.compile(listOf(program), dir.resolve("n"), program.parent, libraryHeaders = mapOf(h.getValue("Lib") to "lib"))
        assertFalse(noPackages.ok)
        assertTrue(noPackages.diagnostics.single().contains("needs a package map"), noPackages.diagnostics.toString())
        val notHeader = Files.writeString(dir.resolve("Plain.kt"), "package plain\n\nfun plain() = 1\n")
        val r = compileAgainst(program, mapOf(h.getValue("Lib") to "lib", h.getValue("Other") to "other", notHeader to "plain"))
        assertFalse(r.ok)
        assertTrue(r.diagnostics.any { "not a gokotlin library header" in it }, r.diagnostics.toString())
    }
}
