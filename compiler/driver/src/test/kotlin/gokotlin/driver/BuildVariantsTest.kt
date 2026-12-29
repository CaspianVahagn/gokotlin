package gokotlin.driver

import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** P-483: what the files of different selections of `@file:GoBuild` files need from each other. */
class BuildVariantsTest {
    private fun write(dir: Path, name: String, text: String): Path = dir.resolve(name).also { Files.createDirectories(it.parent); Files.writeString(it, text) }

    private fun variant(dir: Path, name: String, constraint: String, body: String) =
        write(dir, name, "@file:GoBuild(\"$constraint\")\n\npackage app\n\nimport gokotlin.GoBuild\nimport lib.*\n\n$body\n")

    private fun compile(dir: Path, sources: List<Path>) =
        Driver.compile(sources, dir.resolve("gen"), dir, packages = { PackageTarget("example.com/p/gen/$it", it, dir.resolve("gen/$it")) })

    @Test
    fun `key structs, erased interfaces and default helpers that only a later variant uses are made`(@TempDir dir: Path) {
        val lib = write(dir, "lib/Lib.kt", "package lib\n\ndata class Key(val a: Int, val b: String)\n\nclass Box<T>(val v: T)\n\nprivate val secret = 3\n\nclass Holder {\n    fun f(x: Int = secret): Int = x\n}\n")
        val main = write(dir, "app/Main.kt", "package app\n\nfun main() {\n    println(extra())\n}\n")
        val first = variant(dir, "app/A.kt", "windows", "fun extra(): String = \"\"")
        val later = variant(dir, "app/B.kt", "!windows", "fun extra(): String {\n    val m = mapOf(Key(1, \"a\") to 2)\n    val x: Any = Box(1)\n    return \"\" + m[Key(1, \"a\")] + (x is Box<*>) + Holder().f()\n}")
        val r = compile(dir, listOf(lib, main, first, later))
        assertTrue(r.ok, r.diagnostics.joinToString("\n") + r.internalError.orEmpty())
        val go = Files.readString(dir.resolve("gen/lib/Lib.go"))
        for (name in listOf("type KeyKey struct", "AsKey()", "type BoxAny interface", "func Holder_fDefaultX()")) assertTrue(name in go, "$name in $go")
    }

    @Test
    fun `the accessors of private declarations that only a later variant inlines are made (P-826)`(@TempDir dir: Path) {
        val lib = write(dir, "lib/Lib.kt", "package lib\n\nprivate var n = 3\n\nclass Holder {\n    private fun f(x: Int): Int = x\n    private fun f(s: String): String = s\n    internal inline fun run(b: (Int) -> Unit) { b(f(n)) }\n}\n\ninternal inline fun bump(b: () -> Unit) { n = 4; b() }\n")
        val main = write(dir, "app/Main.kt", "package app\n\nfun main() {\n    println(extra())\n}\n")
        val first = variant(dir, "app/A.kt", "windows", "fun extra(): String = \"\"")
        val later = variant(dir, "app/B.kt", "!windows", "fun extra(): String {\n    var s = 0\n    Holder().run { s += it }\n    bump { s++ }\n    return \"\" + s\n}")
        val r = compile(dir, listOf(lib, main, first, later))
        assertTrue(r.ok, r.diagnostics.joinToString("\n") + r.internalError.orEmpty())
        val go = Files.readString(dir.resolve("gen/lib/Lib.go"))
        val use = Files.readString(dir.resolve("gen/app/B.go"))
        for (name in listOf("NForInline()", "SetNForInline(", "Holder_fForInline(")) assertTrue("func $name" in go && "lib.$name" in use, "$name in $go and $use")
        assertTrue("Holder_fForInline_2" !in go, go)
    }

    @Test
    fun `the start of a companion that only a later variant uses as a value is made (P-654)`(@TempDir dir: Path) {
        val lib = write(dir, "lib/Lib.kt", "package lib\n\ninterface Named {\n    val name: String\n}\n\nclass L {\n    companion object : Named {\n        init { println(\"L\") }\n        override val name = \"l\"\n    }\n}\n")
        val main = write(dir, "app/Main.kt", "package app\n\nfun main() {\n    println(extra())\n}\n")
        val first = variant(dir, "app/A.kt", "windows", "fun extra(): String = \"\"")
        val later = variant(dir, "app/B.kt", "!windows", "fun name(x: Named) = x.name\nfun extra(): String = name(L)")
        val r = compile(dir, listOf(lib, main, first, later))
        assertTrue(r.ok, r.diagnostics.joinToString("\n") + r.internalError.orEmpty())
        val go = Files.readString(dir.resolve("gen/lib/Lib.go"))
        assertTrue("func StartLCompanion() {" in go, go)
        assertTrue("lib.StartLCompanion()" in Files.readString(dir.resolve("gen/app/B.go")))
    }

    @Test
    fun `a spread is copied in a shared file when one variant writes to the vararg (P-507)`(@TempDir dir: Path) {
        val lib = write(dir, "lib/Lib.kt", "package lib\n\ninterface Sink {\n    fun put(vararg xs: Int)\n}\n")
        val main = write(dir, "app/Main.kt", "package app\n\nfun main() {\n    val a = intArrayOf(1)\n    sink().put(*a)\n    fill(*a)\n    size(*a)\n}\n")
        val reads = variant(dir, "app/A.kt", "windows", "class S : Sink { override fun put(vararg xs: Int) {} }\nfun sink(): Sink = S()\nfun fill(vararg xs: Int) {}\nfun size(vararg xs: Int) = xs.size")
        val writes = variant(dir, "app/B.kt", "!windows", "class S : Sink { override fun put(vararg xs: Int) { xs[0] = 9 } }\nfun sink(): Sink = S()\nfun fill(vararg xs: Int) { xs[0] = 8 }\nfun size(vararg xs: Int) = xs.size")
        val r = compile(dir, listOf(lib, main, reads, writes))
        assertTrue(r.ok, r.diagnostics.joinToString("\n") + r.internalError.orEmpty())
        val go = Files.readString(dir.resolve("gen/app/Main.go"))
        for (call in listOf("Sink().Put(slices.Clone(a)...)", "Fill(slices.Clone(a)...)", "Size(a...)")) assertTrue(call in go, "$call in $go")
    }

    @Test
    fun `a text is made early in a shared file when the toString of one variant writes (P-693)`(@TempDir dir: Path) {
        val lib = write(dir, "lib/Lib.kt", "package lib\n\ninterface Shape\n")
        val main = write(dir, "app/Main.kt", "package app\n\nfun main() {\n    val s = shape()\n    println(\"\$s \${if (count > 0) 1 else 2}\")\n}\n")
        val quiet = variant(dir, "app/A.kt", "windows", "var count = 0\nclass S : Shape { override fun toString() = \"s\" }\nfun shape(): Shape = S()")
        val loud = variant(dir, "app/B.kt", "!windows", "var count = 0\nclass S : Shape { override fun toString(): String { count++; return \"s\" } }\nfun shape(): Shape = S()")
        for (sources in listOf(listOf(lib, main, quiet, loud), listOf(lib, main, loud, quiet))) {
            val r = compile(dir, sources)
            assertTrue(r.ok, r.diagnostics.joinToString("\n") + r.internalError.orEmpty())
            val go = Files.readString(dir.resolve("gen/app/Main.go"))
            assertTrue("_t1 := rt.ToString(s)" in go, go)
        }
    }

    @Test
    fun `a shared file whose Go depends on the variant is an error that names both`(@TempDir dir: Path) {
        val main = write(dir, "app/Main.kt", "package app\n\nfun main() {\n    println(conn(\"db\"))\n}\n")
        val win = variant(dir, "app/A.kt", "windows", "fun conn(name: String, port: Int = 3) = name + port").also { Files.writeString(it, Files.readString(it).replace("import lib.*\n", "")) }
        val other = variant(dir, "app/B.kt", "!windows", "fun conn(name: String, port: Int = 4) = name + port").also { Files.writeString(it, Files.readString(it).replace("import lib.*\n", "")) }
        val r = compile(dir, listOf(main, win, other))
        assertEquals(1, r.exitCode)
        val message = r.diagnostics.first()
        assertTrue(message.startsWith("app/Main.kt:4: error: the Go of this file depends on which @file:GoBuild files") && "A.kt" in message && "B.kt" in message, message)
    }

    @Test
    fun `a library header cannot write a package that a class of the same name hides`(@TempDir dir: Path) {
        // Q905
        val lib = write(dir, "src/lib/Lib.kt", "package lib\n\nclass Shop {\n    class kotlin\n    fun name() = \"x\"\n}\n")
        val r = Driver.compileLibrary(listOf(lib), dir.resolve("out"), dir, headerDir = dir.resolve("header"))
        assertTrue(!r.ok && r.diagnostics.any { "a class named `kotlin` hides the package `kotlin`" in it && "write its type" in it }, r.diagnostics.joinToString("\n"))
    }

    @Test
    fun `errors in the standard library alone are an internal error with a message`() {
        // Q202: the build ended with exit code 1 and no line
        val stdlib = gokotlin.frontend.Diagnostic(gokotlin.frontend.Severity.ERROR, "<stdlib>/gokotlin/GoName.kt", 3, 1, "Unresolved reference 'Retention'")
        val user = gokotlin.frontend.Diagnostic(gokotlin.frontend.Severity.ERROR, "src/a.kt", 1, 1, "x")
        val message = Driver.stdlibFailure(listOf(stdlib))
        assertTrue(message != null && message.startsWith("internal error:") && "Unresolved reference 'Retention'" in message, message)
        assertEquals(null, Driver.stdlibFailure(listOf(stdlib, user)))
        assertEquals(null, Driver.stdlibFailure(emptyList()))
    }
}
