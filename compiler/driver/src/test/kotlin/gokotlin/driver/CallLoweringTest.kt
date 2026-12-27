package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** S1-06 (default / named / vararg arguments), S1-05 (string templates) and S1-09 (top-level properties): shape of the generated Go and diagnostics. */
class CallLoweringTest {
    private fun compile(dir: Path, source: String): CompileResult {
        val src = dir.resolve("src").also { Files.createDirectories(it) }.resolve("t.kt")
        Files.writeString(src, source)
        return Driver.compile(listOf(src), dir.resolve("out"), dir)
    }

    private fun go(dir: Path, source: String): String {
        val r = compile(dir, source)
        assertTrue(r.ok, r.diagnostics.toString())
        return Files.readAllLines(dir.resolve("out/t.go")).filterNot { it.startsWith("//line") }.joinToString("\n")
    }

    private fun body(code: String, fn: String): String = code.substringAfter("func $fn(").substringBefore("\n}\n")

    // ---------------------------------------------------------------- the dropped-call bug

    @Test
    fun `a call with an omitted default argument is generated, not dropped`(@TempDir dir: Path) {
        val code = go(dir, "private fun f(a: Int = 1) = a\n\nfun main() {\n    println(f())\n}\n")
        assertTrue("fmt.Println(f(1))" in body(code, "main"), code)
        assertTrue("\"fmt\"" in code, code)
    }

    @Test
    fun `no Go function for a default argument stub exists`(@TempDir dir: Path) {
        val code = go(dir, "private fun f(a: Int = 1, b: String = \"s\") = a\n\nfun main() {\n    println(f())\n}\n")
        assertFalse("default" in code.lowercase(), code)
        assertEquals(1, Regex("(?m)^func f\\(").findAll(code).count(), code)
    }

    @Test
    fun `an unsupported call is a diagnostic with a position, the statement is not dropped`(@TempDir dir: Path) {
        val r = compile(dir, "fun main() {\n    intArrayOf(1).equals(intArrayOf(2))\n}\n")
        assertEquals(1, r.exitCode)
        assertTrue(r.diagnostics.any { it.startsWith("src/t.kt:2:") && "error: unsupported: `IntArray.equals()` has no Go mapping" in it }, r.diagnostics.toString())
        assertFalse(Files.exists(dir.resolve("out/t.go")))
    }

    @Test
    fun `a vararg parameter that is not last is a Go slice parameter, the call passes the slice`(@TempDir dir: Path) {
        // P-428: a last vararg stays a Go variadic; one that is not last is `[]T` in its place, the call builds the slice (`[]int{}` for none, never nil)
        val code = go(dir, "fun v(vararg xs: Int, tail: Int) = xs.size + tail\nfun w(head: Int, vararg ys: Int) = head + ys.size\n\nfun main() {\n    println(v(1, 2, tail = 3))\n    println(v(tail = 3))\n    println(w(1, 2))\n}\n")
        assertTrue("func V(xs []int, tail int) int {" in code, code)
        assertTrue("func W(head int, ys ...int) int {" in code, code)
        val m = body(code, "main")
        assertTrue("V([]int{1, 2}, 3)" in m && "V([]int{}, 3)" in m && "W(1, 2)" in m, m)
    }

    @Test
    fun `a default after a vararg that reads it sees the empty array of a call without elements`(@TempDir dir: Path) {
        // P-428: the empty array is made at the call and moves into a temporary that the vararg and the default read; for a member of a generic class its
        // type is the receiver's instantiation
        val code = go(dir, "class G<T>(val t: T) {\n    fun f(vararg xs: T, n: Int = xs.size): Int = n\n}\n\nfun main() {\n    println(G(\"s\").f())\n    println(G(1).f(2, 3))\n}\n")
        val m = body(code, "main")
        assertTrue("_t1 := []string{}" in m && "NewG(\"s\").F(_t1, len(_t1))" in m, m)
        assertTrue("_t2 := []int{2, 3}" in m && "NewG(1).F(_t2, len(_t2))" in m, m)
    }

    @Test
    fun `a division by a constant zero in an enum argument or a top-level property is no Go constant expression`(@TempDir dir: Path) {
        // P-479: Kotlin throws at run time (in the initialisation, which in Go is the start of the program); Go rejects the constant expression
        val code = go(dir, "const val Z = 0\nenum class E(val v: Int) { A(10 / Z), B(10 % (Z * 2)) }\nval top = 10 / Z\n\nfun main() {\n    println(E.A.v + top)\n}\n")
        assertTrue("10 / rt.ZeroDivisor()" in code, code)
        assertTrue("10 % rt.ZeroDivisor()" in code, code)
        assertFalse("10 / Z" in code, code)
    }

    // ---------------------------------------------------------------- default and named arguments

    @Test
    fun `a default that reads an earlier parameter sees the argument, a side effecting argument runs once`(@TempDir dir: Path) {
        val code = go(dir, "private fun x(): Int = 1\nprivate fun f(a: Int, b: Int = a * 2) = a + b\nfun main() {\n    println(f(3))\n    println(f(x()))\n}\n")
        val m = body(code, "main")
        assertTrue("fmt.Println(f(3, 3*2))" in m, m)
        assertTrue("_t1 := x()" in m && "f(_t1, _t1*2)" in m, m)
    }

    @Test
    fun `a default with a call runs after the passed arguments`(@TempDir dir: Path) {
        val code = go(dir, "private fun y(): Int { println(\"y\"); return 2 }\nprivate fun z(): Int { println(\"z\"); return 3 }\nprivate fun f(a: Int, b: Int = y(), c: Int) = a + b + c\nfun main() {\n    println(f(1, c = z()))\n}\n")
        val m = body(code, "main")
        assertTrue(m.indexOf("_t1 := z()") in 0 until m.indexOf("f(1, y(), _t1)"), m)
    }

    @Test
    fun `named arguments are evaluated in source order and passed positionally`(@TempDir dir: Path) {
        val code = go(dir, "private fun x(): Int { println(\"x\"); return 1 }\nprivate fun y(): Int { println(\"y\"); return 2 }\nprivate fun h(a: Int, b: Int) = a - b\nfun main() {\n    println(h(b = x(), a = y()))\n}\n")
        val m = body(code, "main")
        // P-473: only the argument that moves ahead of the other needs a temporary, x() still runs before y()
        assertTrue(m.indexOf("_t1 := x()") in 0 until m.indexOf("h(y(), _t1)"), m)
    }

    @Test
    fun `defaults of a local function are filled in at its calls`(@TempDir dir: Path) {
        val code = go(dir, "fun main() {\n    val k = 3\n    fun add(a: Int, b: Int = k) = a + b\n    println(add(1))\n}\n")
        assertTrue("add(1, k)" in body(code, "main"), code)
    }

    @Test
    fun `a reference to a function with defaults is a literal that fills them in`(@TempDir dir: Path) {
        val code = go(dir, "private fun greet(n: String, g: String = \"Hi\") = g + n\nfun main() {\n    val f: (String) -> String = ::greet\n    println(f(\"x\"))\n}\n")
        assertTrue("return greet(p0, \"Hi\")" in body(code, "main"), code)
    }

    // ---------------------------------------------------------------- vararg

    @Test
    fun `vararg is a Go variadic, elements spread and mixed`(@TempDir dir: Path) {
        val code = go(
            dir,
            "private fun sum(vararg xs: Int): Int = xs.size\nfun main() {\n    val a = intArrayOf(1, 2)\n    println(sum())\n    println(sum(1, 2))\n    println(sum(*a))\n    println(sum(0, *a, 3))\n}\n",
        )
        assertTrue("func sum(xs ...int) int" in code, code)
        val m = body(code, "main")
        assertTrue("sum()" in m && "sum(1, 2)" in m && "sum(a...)" in m && "sum(append(append([]int{0}, a...), 3)...)" in m, m)
    }

    // ---------------------------------------------------------------- string templates

    @Test
    fun `string parts need no import and literals are merged`(@TempDir dir: Path) {
        val code = go(dir, "fun main() {\n    val a = \"x\"\n    val b = \"y\"\n    println(\"\${a}\${b}\")\n    println(\"p\${a}q\" + \"r\")\n}\n")
        assertFalse("strconv" in code, code)
        val m = body(code, "main")
        assertTrue("fmt.Println(a + b)" in m && "fmt.Println(\"p\" + a + \"qr\")" in m, m)
    }

    @Test
    fun `Int Long Boolean Char and Double interpolate Kotlin style`(@TempDir dir: Path) {
        val code = go(dir, "fun main() {\n    val i = 1\n    val l = 2L\n    val b = true\n    val c = 'c'\n    val d = 1.0\n    println(\"\$i \$l \$b \$c \$d\")\n}\n")
        assertTrue("strconv.Itoa(i)" in code && "strconv.FormatInt(l, 10)" in code && "strconv.FormatBool(b)" in code, code)
        assertTrue("string(c)" in code && "rt.FormatDouble(d)" in code, code)
        assertTrue("\"github.com/CaspianVahagn/gokotlin/rt\"" in code, code)
    }

    @Test
    fun `println of a Double and a Char prints what Kotlin prints`(@TempDir dir: Path) {
        val code = go(dir, "fun main() {\n    val d = 2.0\n    println(d)\n    println(5.0)\n    println('c')\n}\n")
        val m = body(code, "main")
        assertTrue("fmt.Println(rt.FormatDouble(d))" in m && "fmt.Println(\"5.0\")" in m && "fmt.Println(\"c\")" in m, m)
    }

    @Test
    fun `a nullable class reference in a template prints through rt, a nullable value prints its value or null`(@TempDir dir: Path) {
        // a class without toString prints ClassName@hash (P-09, Q107); a nil reference is null
        val boxed = go(dir, "class Box\n\nprivate fun f(b: Box?) = \"\$b\"\n\nfun main() {\n    println(f(null))\n}\n")
        assertTrue("rt.ToString(rt.IfaceOrNil[any](b))" in boxed, boxed)
        val code = go(dir, "private fun f(s: String?, n: Int?) = \"\$s \$n\"\n\nfun main() {\n    println(f(null, 2))\n}\n")
        assertTrue("rt.StrString(s) + \" \" + rt.StrInt(n)" in code, code)
    }

    // ---------------------------------------------------------------- top-level properties

    @Test
    fun `const val is a Go const, other properties are package variables`(@TempDir dir: Path) {
        val code = go(dir, "const val MAX = 10\nconst val BIG = 1L shl 40\nval greeting = \"hi \" + name()\nvar counter = 0\nprivate fun name() = \"x\"\nfun main() {\n    counter++\n    println(counter + MAX)\n}\n")
        assertTrue("const MAX = 10" in code, code)
        assertTrue("const BIG int64 = 1 << 40" in code, code) // as written (P-247)
        assertTrue("var Greeting = \"hi \" + name()" in code, code)
        assertTrue("var Counter = 0" in code, code)
        assertTrue("\tCounter++" in code, code)
    }

    @Test
    fun `an initializer that needs statements becomes an immediately called function`(@TempDir dir: Path) {
        val code = go(dir, "val a = 5\nval label: String = if (a > 3) \"big\" else \"small\"\nfun main() {\n    println(label)\n}\n")
        assertTrue("var Label = func() string {" in code && "}()" in code, code)
    }

    @Test
    fun `a custom accessor is a function`(@TempDir dir: Path) {
        val code = go(dir, "var n = 1\nval twice: Int\n    get() = n * 2\nfun main() {\n    println(twice)\n}\n")
        assertTrue("func GetTwice() int" in code && "fmt.Println(GetTwice())" in code, code)
    }

    @Test
    fun `a var property read before a call that changes it is read first`(@TempDir dir: Path) {
        val code = go(dir, "var c = 0\nprivate fun bump(): Int {\n    c += 10\n    return c\n}\nfun main() {\n    println(c + bump())\n}\n")
        val m = body(code, "main")
        assertTrue("_t1 := C" in m && "_t1 + bump()" in m, m)
    }

    @Test
    fun `a property and a function with the same Kotlin name get distinct Go names`(@TempDir dir: Path) {
        val code = go(dir, "val name = \"x\"\nfun name() = 1\nfun main() {\n    println(name)\n    println(name())\n}\n")
        assertTrue("var Name = \"x\"" in code && "func Name_2() int" in code, code)
        assertTrue("fmt.Println(Name)" in code && "fmt.Println(Name_2())" in code, code)
    }

    @Test
    fun `a lone surrogate in a string is a diagnostic, a surrogate pair is one escape`(@TempDir dir: Path) {
        val r = compile(dir, "fun main() {\n    println(\"a\\uD83Db\")\n}\n")
        assertEquals(1, r.exitCode, r.diagnostics.toString())
        assertTrue(r.diagnostics.any { it.startsWith("src/t.kt:2:") && "lone surrogate" in it }, r.diagnostics.toString())
        val code = go(dir, "fun main() {\n    println(\"\\uD83D\\uDE00\")\n}\n")
        assertTrue("fmt.Println(\"\\U0001f600\")" in code, code)
    }
}
