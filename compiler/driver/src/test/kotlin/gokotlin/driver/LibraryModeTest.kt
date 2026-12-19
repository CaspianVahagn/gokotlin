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

/** P-198d (ADR-0045 B'): a library compiled alone, with the helpers of a demand and no others. */
class LibraryModeTest {
    private fun write(dir: Path, name: String, text: String): Path = dir.resolve(name).also { Files.createDirectories(it.parent); Files.writeString(it, text) }

    private fun demand(keys: List<String> = emptyList(), erased: List<String> = emptyList(), inline: List<String> = emptyList(), defaults: List<String> = emptyList()) =
        LibraryDemand(TreeSet(keys), TreeSet(erased), TreeSet(inline), TreeSet(defaults))

    private val lib = """
        package lib

        data class Point(val x: Int, val y: Int)

        class Box<T>(val value: T) {
            fun describe(): String = "Box(" + value + ")"
        }

        inline fun twice(x: Int): Int = x * 2

        private val defaultGreeting = "hello"

        fun greet(name: String, greeting: String = defaultGreeting): String = greeting + ", " + name

        private val defaultOwner = "nobody"

        class Cart(val owner: String = defaultOwner) {
            private val defaultQty = 1
            fun add(item: String, qty: Int = defaultQty): Int = qty + item.length
        }

        class Holder<T>(val v: T) {
            private val start = 0
            fun at(i: Int = start): Int = i
        }
    """.trimIndent() + "\n"

    /**
     * What the program of [lib] uses that only a program can ask for: one use of each helper kind, the erased interface by a star projection of `Box` (P-391, Q913).
     */
    private val app = """
        package app

        import lib.*

        fun main() {
            val m = mapOf(Point(1, 2) to "a")
            println(m[Point(1, 2)])
            val f = ::twice
            println(f(3))
            println(greet("x"))
            val c = Cart()
            println(c.add("a"))
            println(Holder("s").at())
            val boxes: List<Box<*>> = listOf(Box(1), Box("b"))
            println(boxes.map { it.describe() })
        }
    """.trimIndent() + "\n"

    private val appDemand = demand(listOf("lib.Point"), listOf("lib.Box"), listOf("lib.Twice"), listOf("lib.Greet.greeting", "lib.NewCart.owner", "lib.Cart_Add.qty", "lib.Holder_At.i"))

    /**
     * Equal to A but for the nil guards that library mode adds for everything a program can reach (ADR-0045 "Amended in P-198d" rule 7): [lib] has no non-null array,
     * list, map or set parameter or property, so there are none here; `a program's Go use of the library is assumed` shows them.
     */
    @Test
    fun `the library's Go for a demand is A's Go for a program that makes that demand`(@TempDir dir: Path) {
        val libSrc = write(dir, "lib/Lib.kt", lib)
        val appSrc = write(dir, "app/App.kt", app)
        // A: program and library in one compile, the library in gen/ of the module `m`
        val a = Driver.compile(listOf(appSrc, libSrc), dir.resolve("a"), dir, linePaths = LinePaths.NONE, packages = { k ->
            if (k == "app") PackageTarget("m", "main", dir.resolve("a")) else PackageTarget("m/gen/" + k.replace('.', '/'), Driver.goPackageName(k), dir.resolve("a/gen/" + k.replace('.', '/')))
        })
        assertEquals(0, a.exitCode, a.diagnostics.joinToString("\n"))
        val b = Driver.compileLibrary(listOf(libSrc), dir.resolve("b"), dir, appDemand, linePaths = LinePaths.NONE)
        assertEquals(0, b.exitCode, b.diagnostics.joinToString("\n"))
        val fromA = Files.readString(dir.resolve("a/gen/lib/Lib.go"))
        val fromB = Files.readString(dir.resolve("b/lib/Lib.go"))
        // the copy of P-198e rewrites the import prefix; nothing else may differ for this library
        assertEquals(fromA, fromB.replace(Driver.LIBRARY_IMPORT_PREFIX, "m/gen"))
        for (helper in listOf("type PointKey struct", "func Twice(", "func GreetDefaultGreeting(", "func NewCartDefaultOwner(", "func Cart_addDefaultQty(", "func Holder_atDefaultI[", "type BoxAny interface")) assertTrue(helper in fromB, "$helper missing:\n$fromB")
    }

    @Test
    fun `a program's Go use of the library is assumed`(@TempDir dir: Path) {
        val libSrc = write(dir, "lib/Lib.kt", """
            package lib

            class Doc(val items: List<String>)

            fun firstOrNone(d: Doc): String {
                var held: List<String>? = d.items
                return if (held == null) "none" else "some"
            }

            fun describe(b: ByteArray): String {
                var last: ByteArray? = b
                return if (last == null) "null" else "bytes"
            }

            private fun own(b: ByteArray): String {
                var last: ByteArray? = b
                return if (last == null) "null" else "bytes"
            }

            fun useOwn(): String = own(byteArrayOf(1))
        """.trimIndent() + "\n")
        val appSrc = write(dir, "app/App.kt", "package app\n\nimport lib.*\n\nfun main() {\n    println(firstOrNone(Doc(listOf(\"a\"))) + describe(byteArrayOf(1)) + useOwn())\n}\n")
        // A: the program hands nothing to Go, so the library's Go has no guard
        val a = Driver.compile(listOf(appSrc, libSrc), dir.resolve("a"), dir, linePaths = LinePaths.NONE, packages = { k ->
            if (k == "app") PackageTarget("m", "main", dir.resolve("a")) else PackageTarget("m/gen/" + k.replace('.', '/'), Driver.goPackageName(k), dir.resolve("a/gen/" + k.replace('.', '/')))
        })
        assertEquals(0, a.exitCode, a.diagnostics.joinToString("\n"))
        val fromA = Files.readString(dir.resolve("a/gen/lib/Lib.go"))
        assertFalse("rt.OrEmpty" in fromA || "if b == nil" in fromA || "if items == nil" in fromA, fromA)
        // library mode: any program may, so every reachable class's reads and every reachable function's parameters are guarded; the private function is not
        val b = Driver.compileLibrary(listOf(libSrc), dir.resolve("b"), dir, linePaths = LinePaths.NONE)
        assertEquals(0, b.exitCode, b.diagnostics.joinToString("\n"))
        val fromB = Files.readString(dir.resolve("b/lib/Lib.go"))
        assertTrue("held := rt.OrEmpty(d.Items)" in fromB, fromB)
        assertTrue("func Describe(b []int8) string {\n\tif b == nil {" in fromB, fromB)
        assertTrue("func NewDoc(items []string) *Doc {\n\tif items == nil {" in fromB, fromB)
        assertTrue("func own(b []int8) string {\n\tlast := b" in fromB, fromB)
    }

    @Test
    fun `an empty demand makes no helper, and the names are those of a multi-package build`(@TempDir dir: Path) {
        val libSrc = write(dir, "lib/Lib.kt", lib + "\ninternal fun hidden(): Int = 1\n\nfun show(n: Int): String = \"n\"\nfun show(s: String): String = \"s\"\n")
        val r = Driver.compileLibrary(listOf(libSrc), dir.resolve("out"), dir)
        assertEquals(0, r.exitCode, r.diagnostics.joinToString("\n"))
        // P-300's overload warning is for a library built for Go callers, not for the library of a program
        assertFalse(r.diagnostics.any { "exported overload" in it }, r.diagnostics.joinToString("\n"))
        val go = Files.readString(dir.resolve("out/lib/Lib.go"))
        for (helper in listOf("PointKey", "AsKey", "BoxAny", "func Twice(", "DefaultGreeting", "DefaultOwner", "DefaultQty", "DefaultI")) assertFalse(helper in go, "$helper without a demand:\n$go")
        // one Kotlin package, yet `internal` is exported: the program is another Go package (P-41)
        assertTrue("func Hidden() int" in go, go)
        assertTrue("//line ${Driver.LIBRARY_LINE_BASE}/lib/Lib.kt:" in go, go)
    }

    @Test
    fun `a demanded key struct yields its name to a declaration of the source, so the source's names do not depend on the demand`(@TempDir dir: Path) {
        val libSrc = write(dir, "lib/Lib.kt", "package lib\n\ndata class P(val x: Int)\n\nclass PKey(val s: String)\n")
        val plain = Driver.compileLibrary(listOf(libSrc), dir.resolve("o1"), dir, headerDir = dir.resolve("h1"))
        val keyed = Driver.compileLibrary(listOf(libSrc), dir.resolve("o2"), dir, demand(keys = listOf("lib.P")), headerDir = dir.resolve("h2"))
        assertEquals(0, plain.exitCode, plain.diagnostics.joinToString("\n"))
        assertEquals(0, keyed.exitCode, keyed.diagnostics.joinToString("\n"))
        val go = Files.readString(dir.resolve("o2/lib/Lib.go"))
        assertTrue("type PKey struct" in go && "type PKey_2 struct" in go && "func (p *P) AsKey() PKey_2" in go, go)
        // no rename warning: the yielding name is a helper's
        assertFalse(keyed.diagnostics.any { "PKey" in it }, keyed.diagnostics.joinToString("\n"))
        val h1 = Files.readString(dir.resolve("h1/lib/Lib.kt"))
        val h2 = Files.readString(dir.resolve("h2/lib/Lib.kt"))
        assertTrue("\"type=PKey\"" in h1 && "\"type=PKey\"" in h2, h2)
        assertTrue("\"key=PKey_2\"" in h2 && "key=" !in h1, h2)
    }

    @Test
    fun `a demanded default whose helper the library's own call made is made once`(@TempDir dir: Path) {
        val b = write(dir, "lib/b/B.kt", "package lib.b\n\nprivate val word = \"hi\"\n\nfun greet(name: String, greeting: String = word): String = greeting + name\n")
        val a = write(dir, "lib/a/A.kt", "package lib.a\n\nimport lib.b.greet\n\nfun hello(): String = greet(\"x\")\n")
        val r = Driver.compileLibrary(listOf(a, b), dir.resolve("out"), dir, demand(defaults = listOf("lib.b.Greet.greeting")))
        assertEquals(0, r.exitCode, r.diagnostics.joinToString("\n"))
        val go = Files.readString(dir.resolve("out/lib/b/B.go"))
        assertEquals(1, Regex("func GreetDefaultGreeting\\(").findAll(go).count(), go)
        assertTrue("\"${Driver.LIBRARY_IMPORT_PREFIX}/lib/b\"" in Files.readString(dir.resolve("out/lib/a/A.go")))
    }

    @Test
    fun `library mode is deterministic and needs a package`(@TempDir dir: Path) {
        val libSrc = write(dir, "lib/Lib.kt", lib)
        val all = appDemand + demand(erased = listOf("lib.Box"))
        val r1 = Driver.compileLibrary(listOf(libSrc), dir.resolve("o1"), dir, all, headerDir = dir.resolve("h1"))
        val r2 = Driver.compileLibrary(listOf(libSrc), dir.resolve("o2"), dir, all, headerDir = dir.resolve("h2"))
        assertEquals(0, r1.exitCode, r1.diagnostics.joinToString("\n"))
        assertEquals(Files.readString(dir.resolve("o1/lib/Lib.go")), Files.readString(dir.resolve("o2/lib/Lib.go")))
        assertEquals(Files.readString(dir.resolve("h1/lib/Lib.kt")), Files.readString(dir.resolve("h2/lib/Lib.kt")))
        val loose = write(dir, "loose/Loose.kt", "fun loose(): Int = 1\n")
        val r3 = Driver.compileLibrary(listOf(loose), dir.resolve("o3"), dir)
        assertEquals(1, r3.exitCode)
        assertTrue(r3.diagnostics.any { "loose/Loose.kt: error: a file of a library must declare a package" in it }, r3.diagnostics.joinToString("\n"))
    }
}
