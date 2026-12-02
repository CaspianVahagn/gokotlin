package gokotlin.frontend

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

class FrontendBridgeTest {
    @TempDir
    lateinit var dir: Path

    private fun src(name: String, text: String): Path = dir.resolve(name).also { it.writeText(text) }

    private fun analyze(vararg files: Path) = FrontendBridge.analyze(files.toList(), FrontendOptions(root = dir))

    @Test
    fun `hello resolves against the gokotlin stdlib`() {
        val r = analyze(src("hello.kt", "fun main() {\n    println(\"hi\")\n}\n"))
        r as FrontendResult.Success
        assertEquals(listOf("hello.kt"), r.userFiles.map { Path.of(it.fileEntry.name).fileName.toString() })
        assertTrue(r.stdlibFiles.isNotEmpty())
        assertTrue(r.stdlibFiles.all { it.fileEntry.name.startsWith(StdlibSources.PREFIX) })
        assertEquals(r.irModule.files.size, r.userFiles.size + r.stdlibFiles.size)
    }

    @Test
    fun `type error is a Failure with line and column`() {
        val r = analyze(src("bad.kt", "fun main() {\n    val x: Int = \"s\"\n}\n"))
        r as FrontendResult.Failure
        val d = r.errors.single()
        assertEquals("bad.kt", d.file)
        assertEquals(2, d.line)
        assertEquals(16, d.col) // K2 anchors INITIALIZER_TYPE_MISMATCH at the `=` (col 16), not at the literal
        assertTrue(d.render().startsWith("bad.kt:2:16: error: "), d.render())
    }

    @Test
    fun `unresolved reference is a Failure not an exception`() {
        val r = analyze(src("u.kt", "fun main() { nope() }\n"))
        r as FrontendResult.Failure
        assertEquals("UNRESOLVED_REFERENCE", r.errors.single().id)
        assertEquals(1, r.errors.single().line)
        assertEquals(14, r.errors.single().col)
    }

    @Test
    fun `multi-line position is exact`() {
        val d = (analyze(src("m.kt", "fun main() {\n    println(1)\n    nope()\n}\n")) as FrontendResult.Failure).errors.single()
        assertEquals("m.kt:3:5: error: ${d.message}", d.render())
    }

    @Test
    fun `syntax error is a Failure`() {
        val r = analyze(src("s.kt", "fun main( {\n"))
        r as FrontendResult.Failure
        assertTrue(r.errors.isNotEmpty())
        assertEquals("s.kt", r.errors.first().file)
    }

    @Test
    fun `missing file is a Failure not an exception`() {
        assertTrue(analyze(dir.resolve("absent.kt")) is FrontendResult.Failure)
    }

    @Test
    fun `repeated analysis in one process works`() {
        val p = src("a.kt", "fun f(n: Int): Int = n + 1\n")
        repeat(2) { assertTrue(analyze(p) is FrontendResult.Success) }
    }

    @Test
    fun `fib resolves arithmetic and comparison against the stdlib`() {
        val fib = Path.of("../../tests/golden/fib/fib.kt").toAbsolutePath().normalize()
        assertTrue(analyze(fib) is FrontendResult.Success)
    }

    @Test
    fun `classes enums generics lambdas and try resolve without descriptor builtins (Q20)`() {
        val r = analyze(
            src(
                "rich.kt",
                """
                enum class Color { RED, GREEN }
                open class Base(val n: Int) { open fun f(): Int = n }
                class D(n: Int) : Base(n) { override fun f(): Int = n * 2 }
                fun <T> id(t: T): T = t
                fun main() {
                    val a = arrayOf(1, 2, 3)
                    val s = "x" + 1
                    val fn = { x: Int -> x + 1 }
                    println(fn(2)); println(s); println(Color.RED); println(id(5L)); println(D(2).f() + (2.0 * 3.0).toInt())
                    try { println(a) } catch (e: Throwable) { println(e.message) }
                }
                """.trimIndent(),
            ),
        )
        assertTrue(r is FrontendResult.Success, (r as? FrontendResult.Failure)?.diagnostics?.joinToString("\n").orEmpty())
    }
}
