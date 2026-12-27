package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-741 / P-755 / P-756: a program that is compiled against a library header gets the refusals of a generic key: the header names the type parameters that the dropped
 * bodies use as keys (`keys=`) and the exception classes with an `equals` of their own (`ownEquals=`), the private and local ones included.
 */
class LibraryGenericKeyTest {
    private fun write(dir: Path, name: String, text: String): Path = dir.resolve(name).also { Files.createDirectories(it.parent); Files.writeString(it, text) }

    private val lib = """
        package lib

        fun <T> count(xs: List<T>): Int = xs.toSet().size

        private class Hidden : IllegalStateException() {
            override fun equals(other: Any?) = other is Hidden
            override fun hashCode() = 1
        }

        fun hidden(): IllegalStateException = Hidden()
    """.trimIndent() + "\n"

    private val app = """
        package app

        import lib.*

        fun <T> handedOn(xs: List<T>): Int = count(xs)

        fun main() {
            println(count<Any>(listOf(1, 2)))
            println(handedOn<Exception>(listOf(hidden(), hidden())))
            println(count<IllegalArgumentException>(listOf(IllegalArgumentException())))
            println(count(listOf(mutableListOf(1), mutableListOf(1))))
            println(handedOn(listOf(setOf(1), setOf(1))))
        }
    """.trimIndent() + "\n"

    @Test
    fun `a generic key of a library is refused in the program that is compiled against its header`(@TempDir dir: Path) {
        val libSrc = write(dir, "lib/Lib.kt", lib)
        val appSrc = write(dir, "app/App.kt", app)
        val prefix = Driver.LIBRARY_IMPORT_PREFIX
        val built = Driver.compileLibrary(listOf(libSrc), dir.resolve("b"), dir, gokotlin.backend.LibraryDemand(), dir.resolve("header"))
        assertEquals(0, built.exitCode, built.diagnostics.joinToString("\n"))
        val header = dir.resolve("header/lib/Lib.kt")
        val text = Files.readString(header)
        assertTrue("\"keys=T\"" in text && "ownEquals=`Hidden`:kotlin.IllegalStateException," in text, text)

        val program = Driver.compile(listOf(appSrc), dir.resolve("p"), dir, linePaths = LinePaths.NONE, packages = { k ->
            if (k == "app") PackageTarget("$prefix/app", "main", dir.resolve("p/app")) else PackageTarget("$prefix/$k", k, dir.resolve("p/$k"))
        }, libraryHeaders = mapOf(header to "lib"))
        val all = program.diagnostics.joinToString("\n")
        assertEquals(1, program.exitCode, all)
        assertTrue("App.kt:8:13: error: unsupported: `T` of `count` is `Any` here" in all, all)
        assertTrue("App.kt:9:13: error: unsupported: `T` of `handedOn` is `Exception` here" in all && "the exception class `Hidden`" in all, all)
        // no class below IllegalArgumentException has an equals of its own
        assertTrue("App.kt:10:" !in all, all)
        // P-756
        assertTrue("App.kt:11:13: error: unsupported: `T` of `count` is `MutableList<Int>` here" in all, all)
        assertTrue("App.kt:12:13: error: unsupported: `T` of `handedOn` is `Set<Int>` here" in all, all)
    }
}
