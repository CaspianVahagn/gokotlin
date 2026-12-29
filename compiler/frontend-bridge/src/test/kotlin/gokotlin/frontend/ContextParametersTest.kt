package gokotlin.frontend

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/** P-810: what is refused about context parameters; the usual positions and the texts are in the goldens `context_parameters_*unsupported`. */
class ContextParametersTest {
    @TempDir
    lateinit var dir: Path

    private fun analyse(code: String): List<Diagnostic> {
        val file = dir.resolve("f.kt").also { it.writeText("class Log { fun add(s: String) = println(s) }\ncontext(l: Log) fun work() { l.add(\"w\") }\n$code\n") }
        return FrontendBridge.analyze(listOf(file), FrontendOptions(root = dir)).diagnostics
    }

    /** `line:col id`; line 1 is the first one of [code]. */
    private fun found(code: String): List<String> = analyse(code).map { "${it.line - 2}:${it.col} ${it.id}" }

    @Test
    fun `Kotlin's rules hold in the body of a function too`() {
        assertEquals(listOf("1:14 UNSUPPORTED"), found("fun main() { context(l: Log) val z = 1 }"))
        assertEquals(listOf("1:14 UNSUPPORTED"), found("fun main() { context(l: Log) class C }"))
        assertEquals(listOf("1:29 NAMED_CONTEXT_PARAMETER_IN_FUNCTION_TYPE"), found("fun main() { val f: context(l: Log) () -> Unit = { } }"))
    }

    @Test
    fun `an error is there once when the call next to it is ambiguous`() {
        val found = found("fun amb(a: Int, b: Any) { }\nfun amb(a: Any, b: Int) { }\ncontext(l: Log) class C\nfun main() { amb(1, 2) }")
        assertEquals(listOf("3:1 UNSUPPORTED", "4:14 OVERLOAD_RESOLUTION_AMBIGUITY"), found)
    }

    @Test
    fun `a reference names the lambda to write`() {
        fun message(code: String) = analyse(code).single { it.id == "CALLABLE_REFERENCE_TO_CONTEXTUAL_DECLARATION" }.message.substringAfter("; ")
        assertEquals("write a lambda that calls it: { work() }", message("fun main() { with(Log()) { val f = ::work } }"))
        assertEquals("write a lambda that calls it: { n, s -> two(n, s) }", message("context(l: Log) fun two(n: Int, s: String) { }\nfun main() { with(Log()) { val f = ::two } }"))
        assertEquals("write a lambda that reads it: { size }", message("context(l: Log) val size: Int get() = 1\nfun main() { with(Log()) { val f = ::size } }"))
        assertEquals("write a lambda that calls it", message("class C { context(l: Log) fun m() { } }\nfun main() { with(Log()) { val f = C()::m } }"))
    }

    @Test
    fun `allowed declarations and uses have no diagnostics`() {
        assertEquals(emptyList<String>(), found("context(_: Log) fun a() = work()\nfun b(f: context(Log) () -> Unit) = f(Log())\nfun main() { context(Log(), 1) { a(); println(contextOf<Int>()) }; b { work() } }"))
    }
}
