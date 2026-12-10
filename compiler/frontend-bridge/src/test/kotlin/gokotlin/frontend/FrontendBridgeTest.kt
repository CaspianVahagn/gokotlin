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
    fun `an ambiguity between two star imports names the packages and the imports that choose (P-162)`() {
        val a = src("a.kt", "package a\n\nfun f(): Int = 1\nval Int.seconds: Int get() = this\n")
        val b = src("b.kt", "package b\n\nfun f(): Int? = 2\nval Int.seconds: Int get() = this * 2\n")
        val main = src("main.kt", "import a.*\nimport b.*\n\nfun main() {\n    println(f())\n    println(5.seconds)\n}\n")
        val errors = (analyze(a, b, main) as FrontendResult.Failure).errors
        assertEquals(listOf("OVERLOAD_RESOLUTION_AMBIGUITY", "OVERLOAD_RESOLUTION_AMBIGUITY"), errors.map { it.id }, errors.joinToString("\n"))
        val (call, prop) = errors
        assertEquals(5, call.line)
        assertEquals(
            listOf("Overload resolution ambiguity between candidates:", "fun f(): Int  (a.f)", "fun f(): Int?  (b.f)", "Import the one you mean by name: `import a.f` or `import b.f`."),
            call.message.lines().let { listOf(it[0]) + it.subList(1, 3).sorted() + it.drop(3) },
        )
        assertEquals(6, prop.line)
        assertEquals(
            listOf("Overload resolution ambiguity between candidates:", "val Int.seconds: Int  (a.seconds)", "val Int.seconds: Int  (b.seconds)", "Import the one you mean by name: `import a.seconds` or `import b.seconds`."),
            prop.message.lines().let { listOf(it[0]) + it.subList(1, 3).sorted() + listOf(it[3].replace("`import b.seconds` or `import a.seconds`", "`import a.seconds` or `import b.seconds`")) },
        )
    }

    @Test
    fun `an ambiguity between overloads of one package is qualified without an import hint (P-162)`() {
        val main = src("o.kt", "package p\n\nfun h(a: Any, b: String) = 1\nfun h(a: String, b: Any) = 2\n\nfun main() {\n    println(h(\"x\", \"y\"))\n}\n")
        val d = (analyze(main) as FrontendResult.Failure).errors.single()
        assertEquals("OVERLOAD_RESOLUTION_AMBIGUITY", d.id)
        assertEquals(
            listOf("Overload resolution ambiguity between candidates:", "fun h(a: Any, b: String): Int  (p.h)", "fun h(a: String, b: Any): Int  (p.h)"),
            d.message.lines().let { listOf(it[0]) + it.drop(1).sorted() },
        )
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
