package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-765 / P-766: a program that is compiled against a library header, which has no initializers and no bodies: the type argument for a property of the library whose Go
 * variable may have the type of its value, and the message for a `T` that a dropped body uses as `T?` inside another type.
 */
class LibraryGenericArgumentTest {
    private fun write(dir: Path, name: String, text: String): Path = dir.resolve(name).also { Files.createDirectories(it.parent); Files.writeString(it, text) }

    private val lib = """
        package lib

        class Key<V>(val value: V)

        val byId = compareBy<Int> { it }

        var current: Comparator<Int> = compareBy { it }

        fun <T> gaps(x: T): Int { val xs = listOf<T?>(x, null); return xs.size }
    """.trimIndent() + "\n"

    private fun compile(dir: Path, main: String): Pair<Int, String> {
        val libSrc = write(dir, "lib/Lib.kt", lib)
        val appSrc = write(dir, "app/App.kt", "package app\n\nimport lib.*\n\nfun main() {\n$main\n}\n")
        val prefix = Driver.LIBRARY_IMPORT_PREFIX
        val built = Driver.compileLibrary(listOf(libSrc), dir.resolve("b"), dir, gokotlin.backend.LibraryDemand(), dir.resolve("header"))
        assertEquals(0, built.exitCode, built.diagnostics.joinToString("\n"))
        val program = Driver.compile(listOf(appSrc), dir.resolve("p"), dir, linePaths = LinePaths.NONE, packages = { k ->
            if (k == "app") PackageTarget("$prefix/app", "main", dir.resolve("p/app")) else PackageTarget("$prefix/$k", k, dir.resolve("p/$k"))
        }, libraryHeaders = mapOf(dir.resolve("header/lib/Lib.kt") to "lib"))
        val go = dir.resolve("p/app/App.go")
        return program.exitCode to program.diagnostics.joinToString("\n") + (if (Files.exists(go)) Files.readString(go) else "")
    }

    @Test
    fun `the type argument is written for a property of a library that may have the Go type of its value`(@TempDir dir: Path) {
        val (exit, text) = compile(dir, "    val c = byId\n    val ks: List<Key<Comparator<Int>>> = listOf(Key(byId), Key(c), Key(current))\n    println(ks.size)")
        assertEquals(0, exit, text)
        assertTrue("lib.NewKey[rt.Comparator[int]](lib.ById)" in text && "lib.NewKey[rt.Comparator[int]](c)" in text, text)
    }

    @Test
    fun `the message for a nullable use in a dropped body names no type`(@TempDir dir: Path) {
        val (exit, text) = compile(dir, "    println(gaps(1))")
        assertEquals(1, exit, text)
        assertTrue("App.kt:6:13: error: unsupported: `T` of `gaps` is `Int` here, but it has to be a nullable type, because `gaps` uses a `T?` inside another type. Write `Int?` for `T`" in text, text)
    }
}
