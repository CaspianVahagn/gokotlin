package gokotlin.frontend

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/** P-801: one error for each `context(...)`; the usual positions and their texts are in the goldens `context_parameters_unsupported` and `context_parameter_types_unsupported`. */
class ContextParametersTest {
    @TempDir
    lateinit var dir: Path

    private fun analyse(vararg files: String): List<Diagnostic> {
        val paths = files.mapIndexed { i, code -> dir.resolve("f$i.kt").also { it.writeText((if (i == 0) "class Log { fun add(s: String) = println(s) }\n" else "") + code + "\n") } }
        return FrontendBridge.analyze(paths, FrontendOptions(root = dir)).diagnostics
    }

    /** `line:col` (the first line is the one after the prelude) of our error, with the id of any other diagnostic. */
    private fun found(vararg files: String): List<String> =
        analyse(*files).map { d -> "${if (d.file == "f0.kt") d.line - 1 else "${d.file}:${d.line}"}:${d.col}" + if (d.id == "CONTEXT_PARAMETERS_NOT_SUPPORTED") "" else " ${d.id}" }

    private fun wayOut(code: String): String = analyse(code).single().message.substringAfter("; ")

    @Test
    fun `positions that Kotlin refuses too have the one error`() {
        assertEquals(listOf("1:1"), found("context(l: Log) interface I"))
        assertEquals(listOf("1:1"), found("context(l: Log) object O"))
        assertEquals(listOf("1:16"), found("enum class E { context(l: Log) A }"))
        assertEquals(listOf("1:1"), found("context(l: Log) typealias T = Int"))
        assertEquals(listOf("1:9"), found("class B context(l: Log) constructor(val n: Int)"))
        assertEquals(listOf("1:25"), found("class B(val n: Int) { ; context(l: Log) constructor() : this(1) }"))
        assertEquals(listOf("1:24"), found("class A { val x: Int ; context(l: Log) init { }; init { x = 1 } }"))
        assertEquals(listOf("1:22"), found("class A { val x: Int context(l: Log) get() = 1 }"))
        assertEquals(listOf("1:1"), found("context(l: Log) val x: Int by lazy { 1 }"))
        assertEquals(listOf("1:11"), found("class X : context(Log) () -> Unit { override fun invoke(l: Log) { } }"))
        assertEquals(listOf("1:14"), found("fun main() { context(l: Log) val z = 1; println(z) }"))
        assertEquals(listOf("1:1"), found("context(l: Log) context(s: String) fun two() { l.add(s) }"))
    }

    @Test
    fun `types in types`() {
        assertEquals(listOf("1:19", "1:48"), found("fun f(vararg xs: (context(Log) () -> Unit)?): (context(Log) (Int) -> Unit)? = null"))
        assertEquals(listOf("2:21"), found("fun <T : Any> id(t: T) = t\nval g = id<Map<Int, context(Log) () -> Unit>>(mapOf())"))
        assertEquals("write the context as the first parameter, which a lambda names and a call passes: String.(Log, n: Int, (Log) -> Unit) -> Unit",
            wayOut("val q: context(Log) String.(/* a */ n: Int, context(Log)\n   () -> Unit) -> Unit = { a, b -> }"))
    }

    @Test
    fun `the way out spells names and types`() {
        assertEquals("make 'l', 'f' and 'p3' ordinary parameters and pass them at each call: fun `a b`(l: Map<String, Int>, f: () -> Unit, p3: (Log) -> Unit, ...)",
            wayOut("context(l /* c */ : /* d */ Map<\n   String, Int>, f: () -> Unit, _: context(Log) () -> Unit) fun `a b`(x: Int) { }"))
        assertEquals("replace '`my x`' by two functions that take '`in`', fun String.`my x`(`in`: Log) and fun String.`setMy x`(`in`: Log, ...)",
            wayOut("context(`in`: Log) var String.`my x`: Int get() = 1\n  set(v) { }"))
        assertEquals("remove 'infix', make 'l' an ordinary parameter and call 'inf' by its name: fun Int.inf(l: Log, ...)", wayOut("context(l: Log) infix fun Int.inf(o: Int) = o"))
    }

    @Test
    fun `uses have no error of their own`() {
        val work = "context(l: Log) fun work(n: Int = 1) { l.add(\"\$n\") }\n"
        assertEquals(listOf("1:1"), found(work + "fun main() { work() }"))
        assertEquals(listOf("1:1"), found(work + "fun main() { val f = ::work; f(1); with(Log()) { listOf(1).forEach(::work) }; println(::work.name) }"))
        assertEquals(listOf("1:1", "f1.kt:1:19 UNRESOLVED_REFERENCE"), found(work, "fun g() { work(); nosuch() }"))
        // only what the reference explains: an `f` that shadows it, or another failed name, stays
        assertEquals(listOf("1:1", "2:65 UNRESOLVED_REFERENCE"), found(work + "fun main() { val f = ::work; run { val f = listOf(1); println(f.nosuch) } }"))
    }

    @Test
    fun `a function called context is an ordinary one`() {
        assertEquals(emptyList<String>(), found("fun context(l: Log) = l\nfun <R> context(l: Log, f: () -> R): R = f()\nfun main() { val context = context(Log()); context.add(\"x\"); context(context) { println(1) } }"))
        val hint = analyse("fun main() { context(1) }").single().message
        assertTrue("context parameters" !in hint) { hint }
    }

    @Test
    fun `Suppress does not let one through`() = assertEquals(listOf("1:47"), found("@Suppress(\"CONTEXT_PARAMETERS_NOT_SUPPORTED\") context(l: Log) fun f() { l.add(\"x\") }"))

    @Test
    fun `an incomplete one is the syntax error`() {
        assertTrue(analyse("context() fun f() { }", "context(l: Log)").let { all -> all.isNotEmpty() && all.none { it.id == "CONTEXT_PARAMETERS_NOT_SUPPORTED" } })
    }
}
