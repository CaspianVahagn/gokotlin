package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** S2-01: the IR inliner leaves no helper, no closure and no stdlib call in the generated Go. */
class InlineTest {
    private fun go(dir: Path, kt: String): String {
        val src = dir.resolve("m.kt")
        Files.writeString(src, kt)
        val r = Driver.compile(listOf(src), dir.resolve("out"), dir)
        assertTrue(r.ok, r.diagnostics.toString())
        return Files.readString(dir.resolve("out/m.go"))
    }

    @Test
    fun `an inline function whose calls were all inlined has no Go function and no func literal`(@TempDir dir: Path) {
        val text = go(dir, "inline fun twice(f: () -> Unit) { f(); f() }\nfun main() { twice { println(\"x\") } }\n")
        assertFalse("func Twice" in text || "func twice" in text, text)
        assertFalse("func(" in text.substringAfter("func main"), text)
        assertEquals(2, Regex("fmt\\.Println\\(\"x\"\\)").findAll(text).count(), text)
    }

    @Test
    fun `scope functions and repeat disappear`(@TempDir dir: Path) {
        val text = go(dir, "fun main() {\n    val n = 5.let { it * 2 }\n    println(n)\n    repeat(n) { println(it) }\n}\n")
        assertFalse(Regex("\\b(let|repeat)\\b\\(").containsMatchIn(text), text)
        assertTrue("for it := 0; it < n; it++" in text, text)
    }

    @Test
    fun `an argument with side effects is evaluated once, before the body`(@TempDir dir: Path) {
        val text = go(dir, "fun arg(): Int { println(\"a\"); return 1 }\ninline fun twiceUse(x: Int): Int = x + x\nfun main() { println(twiceUse(arg())) }\n")
        assertEquals(1, Regex("Arg\\(\\)").findAll(text.substringAfter("func main")).count(), text)
    }

    @Test
    fun `nested it lambdas compile to distinct, non-shadowing Go names`(@TempDir dir: Path) {
        val text = go(dir, "fun f(): Int = 1\nfun g(x: Int): Int = x\nfun main() {\n    val r = f().let { g(it).let { g(it) + it } }\n    println(r)\n}\n")
        assertFalse(Regex("\\bit := it\\b").containsMatchIn(text), text)
        assertEquals(1, Regex("\\bF\\(\\)").findAll(text.substringAfter("func main")).count(), text)
    }

    @Test
    fun `a callee variable cannot capture a user variable of the same name`(@TempDir dir: Path) {
        val text = go(dir, "inline fun f(a: Int): Int { val x = 10; return a + x }\nfun main() {\n    val x = 1\n    println(f(x))\n}\n")
        assertTrue("x_1" in text, text)
    }
}
