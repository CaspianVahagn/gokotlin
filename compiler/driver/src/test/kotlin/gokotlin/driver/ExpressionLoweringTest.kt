package gokotlin.driver

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostics
import gokotlin.backend.GoktOrigins
import gokotlin.backend.Phases
import gokotlin.frontend.FrontendBridge
import gokotlin.frontend.FrontendOptions
import gokotlin.frontend.FrontendResult
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** S1-02 / S1-01: shape of the generated Go for the expression -> statement lowering and the primitive operators. */
class ExpressionLoweringTest {
    private fun go(dir: Path, source: String): String {
        val src = dir.resolve("src").also { Files.createDirectories(it) }.resolve("t.kt")
        Files.writeString(src, source)
        val r = Driver.compile(listOf(src), dir.resolve("out"), dir)
        assertTrue(r.ok, r.diagnostics.toString())
        return Files.readAllLines(dir.resolve("out/t.go")).filterNot { it.startsWith("//line") }.joinToString("\n")
    }

    private fun body(code: String, fn: String): String = code.substringAfter("func $fn(").substringBefore("\n}\n")

    @Test
    fun `if as initializer declares the variable and assigns it in each branch`(@TempDir dir: Path) {
        val code = go(dir, "private fun f(x: Int): String {\n    val s = if (x > 0) \"pos\" else \"neg\"\n    return s\n}\n")
        val f = body(code, "f")
        assertTrue("var s string\n\tif x > 0 {\n\t\ts = \"pos\"\n\t} else {\n\t\ts = \"neg\"\n\t}" in f && "_t" !in f, f)
    }

    @Test
    fun `if as a statement allocates no temporary`(@TempDir dir: Path) {
        val code = go(dir, "private fun f(x: Int) {\n    if (x > 0) println(1) else println(2)\n    when {\n        x < 0 -> println(3)\n        else -> println(4)\n    }\n}\n")
        assertFalse("_t" in code, code)
    }

    @Test
    fun `Nothing branch assigns nothing`(@TempDir dir: Path) {
        val code = go(dir, "private fun f(c: Boolean): Int {\n    val v = if (c) 1 else return 2\n    return v\n}\n")
        val f = body(code, "f")
        assertTrue("} else {\n\t\treturn 2\n\t}" in f, f)
    }

    @Test
    fun `earlier impure operand is spilled before a hoisted if, pure ones are not`(@TempDir dir: Path) {
        val code = go(dir, "private var n = 0\nprivate fun a(): Int = ++n\nprivate fun g(x: Int, y: Int): Int = x + y\nprivate fun f(c: Boolean, k: Int): Int {\n    val p = g(k, if (c) 1 else 2)\n    return g(a(), if (c) 1 else 2) + p\n}\n")
        val f = body(code, "f")
        assertTrue("g(k, _t1)" in f, f)
        assertTrue("_t2 := a()" in f && "g(_t2, _t3)" in f, f)
    }

    @Test
    fun `else if chain assigns one variable`(@TempDir dir: Path) {
        val code = go(dir, "private fun f(x: Int): Int {\n    val v = if (x < 0) 1 else if (x == 0) 2 else 3\n    return v\n}\n")
        assertEquals(1, Regex("var v int").findAll(body(code, "f")).count(), code) // P-141: the variable itself, no result temporary
        assertFalse("_t" in body(code, "f"), code)
    }

    @Test
    fun `every temporary is used`(@TempDir dir: Path) {
        for (case in listOf("expr_if", "expr_when", "expr_order")) {
            val src = caseSource("golden", case)
            val r = Driver.compile(listOf(src), dir.resolve(case), dir)
            assertTrue(r.ok, r.diagnostics.toString())
            val text = Files.readString(dir.resolve("$case/$case.go"))
            for (fn in text.split("\nfunc ").drop(1)) {
                for (t in Regex("_t\\d+").findAll(fn).map { it.value }.toSet()) {
                    assertTrue(Regex("\\b$t\\b").findAll(fn).count() >= 2, "$case: $t declared but never used in\n$fn")
                }
            }
        }
    }

    @Test
    fun `while with a statement-needing condition re-evaluates it every iteration`(@TempDir dir: Path) {
        val code = go(dir, "private fun f(): Int {\n    var i = 0\n    while (if (i < 3) true else false) { i = i + 1 }\n    return i\n}\n")
        val f = body(code, "f")
        assertTrue("for {\n\t\tvar _t1 bool" in f && "if !_t1 {\n\t\t\tbreak" in f, f)
    }

    @Test
    fun `primitive operators become Go operators and conversions`(@TempDir dir: Path) {
        val code = go(
            dir,
            "private fun f(a: Int, l: Long, c: Char, d: Double): Int {\n" +
                "    val x: Long = a.toLong() * 2\n    val y = a + l\n    val u = a ushr 3\n    val v = l ushr 3\n    val z = c + 1\n" +
                "    val m = d % 2.0\n    var n = 0\n    n++\n    n += 2\n    return c.code + u + (a shl 1) + n + m.toInt() + (v + x + y + z.code).toInt()\n}\n",
        )
        for (want in listOf("x := int64(a) * 2", "y := int64(a) + l", "u := int(uint(a) >> 3)", "v := int64(uint64(l) >> 3)", "z := c + 1", "m := math.Mod(d, 2.0)", "n++", "n += 2", "int(c)", "a<<1")) {
            assertTrue(want in code, "missing `$want` in\n$code")
        }
    }

    @Test
    fun `Char passed as Any is printed as the character, not as a number`(@TempDir dir: Path) {
        // S1-05 / Q39: a rune given to fmt prints as its code, so the character is passed as the string Kotlin prints
        val code = go(dir, "fun main() {\n    val c = 'a'\n    println(c)\n    println('b')\n}\n")
        assertTrue("fmt.Println(string(c))" in code && "fmt.Println(\"b\")" in code, code)
    }

    private fun diagnostics(dir: Path, source: String): List<String> {
        val src = dir.resolve("src").also { Files.createDirectories(it) }.resolve("d.kt")
        Files.writeString(src, source)
        val r = Driver.compile(listOf(src), dir.resolve("out"), dir)
        assertEquals(1, r.exitCode, r.diagnostics.toString())
        return r.diagnostics
    }

    // ---------------------------------------------------------------- S1-03 when

    @Test
    fun `when on constants is a switch and needs no subject temporary for a parameter`(@TempDir dir: Path) {
        val f = body(go(dir, "private fun f(x: Int): Int {\n    when (x) {\n        1, 2 -> return 10\n        3 -> return 20\n        else -> return 30\n    }\n}\n"), "f")
        assertTrue("switch x {\n\tcase 1, 2:" in f && "\tcase 3:" in f && "\tdefault:" in f, f)
        assertFalse("_t" in f, f)
    }

    @Test
    fun `repeated constants keep the first branch only`(@TempDir dir: Path) {
        val f = body(go(dir, "private fun f(x: Int): Int {\n    return when (x) {\n        1 -> 10\n        1, 2 -> 20\n        2 -> 30\n        else -> 40\n    }\n}\n"), "f")
        assertEquals(1, Regex("case 1").findAll(f).count(), f)
        assertEquals(1, Regex("case 2").findAll(f).count(), f)
        assertTrue("return 10" in f && "return 20" in f && "30" !in f, f) // P-242: the value of a `when` in return position is returned per case
    }

    @Test
    fun `when with a range branch or on a Double stays an if chain`(@TempDir dir: Path) {
        val code = go(dir, "private fun f(x: Int, d: Double): Int {\n    val a = when (x) {\n        0 -> 1\n        in 1..5 -> 2\n        else -> 3\n    }\n    val b = when (d) {\n        1.5 -> 1\n        else -> 2\n    }\n    return a + b\n}\n")
        assertFalse("switch" in code, code)
        assertTrue("if x == 0 {" in code && "x >= 1 && x <= 5" in code && "d == 1.5" in code, code)
    }

    @Test
    fun `subject with an effect is evaluated once as the switch tag`(@TempDir dir: Path) {
        val code = go(dir, "private fun g(): Int = 1\nprivate fun f(): Int {\n    when (g()) {\n        1 -> return 1\n        else -> return 2\n    }\n}\n")
        val f = body(code, "f")
        assertEquals(1, Regex("g\\(\\)").findAll(f).count(), f)
        assertTrue("_t1 := g()" !in f && "switch g() {" in f, f) // the temporary is folded into the tag (Q46)
    }

    @Test
    fun `break in a switch inside a loop names the loop, a plain break does not`(@TempDir dir: Path) {
        val code = go(
            dir,
            "private fun f(n: Int) {\n    for (i in 0..n) {\n        when (i) {\n            1 -> break\n            else -> println(i)\n        }\n    }\n}\n" +
                "private fun g(n: Int) {\n    for (i in 0..n) {\n        if (i == 1) break\n    }\n}\n",
        )
        assertTrue("loop:\n\tfor i := 0; i <= n; i++ {" in body(code, "f") && "break loop" in body(code, "f"), code)
        assertFalse("loop" in body(code, "g"), code)
    }

    @Test
    fun `type tests on one subject select the type switch strategy`(@TempDir dir: Path) {
        // classes arrive with S3, so this checks the strategy on IR: nothing maps `Any` to Go yet
        val src = dir.resolve("t.kt")
        Files.writeString(src, "private fun f(a: Any): Int {\n    return when (a) {\n        is Int -> 1\n        is String, is Char -> 2\n        else -> 3\n    }\n}\n" +
            "private fun g(a: Any, n: Int): Int {\n    return when (a) {\n        is Int -> 1\n        !is String -> 2\n        else -> 3\n    }\n}\n")
        val repo = Path.of("../..").toAbsolutePath().normalize()
        val fe = FrontendBridge.analyze(listOf(src), FrontendOptions(root = repo)) as FrontendResult.Success
        Phases.run(fe.irModule, GoktContext(fe.irBuiltIns, GoktDiagnostics()))
        val origins = HashMap<String, MutableList<Any?>>()
        for (file in fe.userFiles) for (fn in file.declarations.filterIsInstance<IrSimpleFunction>()) {
            val list = origins.getOrPut(fn.name.asString()) { ArrayList() }
            fn.body!!.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitWhen(expression: IrWhen) { list += expression.origin; super.visitWhen(expression) }
            }, null)
        }
        assertEquals(1, origins.getValue("f").count { it == GoktOrigins.TYPE_SWITCH }, origins.getValue("f").toString())
        assertTrue(GoktOrigins.TYPE_SWITCH !in origins.getValue("g"), origins.getValue("g").toString()) // `!is` is no type switch case
    }

    // ---------------------------------------------------------------- S1-04 loops

    @Test
    fun `a counting loop has no range object and a non-constant bound is read once`(@TempDir dir: Path) {
        val code = go(dir, "private fun h(): Int = 3\nprivate fun f() {\n    for (i in 0..h()) println(i)\n}\n")
        val f = body(code, "f")
        assertTrue("_t1 := h()\n" in f && "for i := 0; i <= _t1; i++ {" in f, f)
        assertFalse("Range" in code || "iterator" in code.lowercase(), code)
    }

    @Test
    fun `do while keeps the condition inside the body scope`(@TempDir dir: Path) {
        val f = body(go(dir, "private fun f(n: Int): Int {\n    var k = n\n    do {\n        val h = k / 2\n        k = h\n    } while (h > 1)\n    return k\n}\n"), "f")
        assertTrue("for {\n\t\th := k / 2\n\t\tk = h\n\t\tif h <= 1 {\n\t\t\tbreak" in f, f)
    }

    @Test
    fun `unsupported loop forms are reported with a position`(@TempDir dir: Path) {
        val step = diagnostics(dir, "private fun f(k: Int) {\n    for (i in 0..10 step k) println(i)\n}\n")
        assertTrue(step.any { "d.kt:2:" in it && "non-constant step" in it }, step.toString())
        val zero = diagnostics(dir, "private fun f() {\n    for (i in 0..10 step 0) println(i)\n}\n")
        assertTrue(zero.any { "step must be positive" in it }, zero.toString())
        val range = diagnostics(dir, "private fun f(r: IntRange) {\n    for (i in r) println(i)\n}\n")
        assertTrue(range.any { "for loop over IntRange" in it }, range.toString())
    }

    @Test
    fun `continue in a do-while keeps the test (Q42)`(@TempDir dir: Path) {
        val header = body(go(dir, "private fun f() {\n    var i = 0\n    do {\n        i++\n        if (i < 3) continue\n    } while (i < 5)\n}\n"), "f")
        assertTrue("for _t1 := true; _t1; _t1 = i < 5 {" in header && "continue" in header, header)
        val label = body(go(dir, "private fun f() {\n    var i = 0\n    do {\n        val k = i++\n        if (k < 3) continue\n    } while (k < 5)\n}\n"), "f")
        assertTrue("goto cont" in label && "cont:\n" in label, label)
    }

    @Test
    fun `a declaration that was renamed by a clash is reported as a warning (Q56)`(@TempDir dir: Path) {
        val src = dir.resolve("src").also { Files.createDirectories(it) }.resolve("d.kt")
        Files.writeString(src, "fun greet() = 1\nfun Greet() = 2\nfun main() {\n    println(greet() + Greet())\n}\n")
        val r = Driver.compile(listOf(src), dir.resolve("out"), dir)
        assertEquals(0, r.exitCode, r.diagnostics.toString())
        assertTrue(r.diagnostics.any { "d.kt:2:1: warning:" in it && "Greet_None_2" in it }, r.diagnostics.toString())
    }

    // ---------------------------------------------------------------- S1-11 unused locals

    @Test
    fun `only never-read locals get a blank assignment`(@TempDir dir: Path) {
        val f = body(go(dir, "private fun f(): Int {\n    val a = 1\n    var b = 2\n    b = 3\n    var c = 0\n    c++\n    val d = 4\n    return d\n}\n"), "f")
        assertTrue("_ = a" in f && "_ = b" in f, f)
        assertFalse("_ = c" in f || "_ = d" in f, f) // `c++` counts as a use in Go, `d` is returned
    }

    // ---------------------------------------------------------------- S1-07 / S1-08 closures

    @Test
    fun `temporaries restart in every func literal and a closure variable is not boxed`(@TempDir dir: Path) {
        val code = go(dir, "private fun f(c: Boolean): Int {\n    var n = 0\n    val g = { x: Int -> n += x; if (c) 1 else 2 }\n    val h = if (c) 3 else 4\n    return g(1) + h\n}\n")
        val f = body(code, "f")
        assertFalse("_t1" in f, f) // P-242: the literal returns per branch, f declares h itself (P-141)
        assertTrue("return 1" in f && "return 2" in f, f)
        assertTrue("var h int" in f, f)
        assertFalse("Ref" in code || "&n" in code || "new(" in code, code)
        assertTrue("n += x" in f, f)
    }

    @Test
    fun `a var written by a closure is read before a later call, as in Kotlin`(@TempDir dir: Path) {
        val code = go(dir, "private fun g(a: Int, b: Int): Int = a * 10 + b\nprivate fun f(): Int {\n    var c = 0\n    fun bump(): Int {\n        c++\n        return c\n    }\n    return g(c, bump())\n}\n")
        val f = body(code, "f")
        assertTrue("_t1 := c\n" in f && "g(_t1, bump())" in f, f)
        // no closure writes the variable: no spill, the output of plain code does not change
        val plain = body(go(dir, "private fun g(a: Int, b: Int): Int = a * 10 + b\nprivate fun h(): Int = 1\nprivate fun f(): Int {\n    var c = 0\n    c = 2\n    return g(c, h())\n}\n"), "f")
        assertFalse("_t1" in plain, plain)
    }

    @Test
    fun `a local function that is never called keeps Go compiling`(@TempDir dir: Path) {
        val f = body(go(dir, "private fun f() {\n    fun unused(x: Int) = x\n    fun used() {}\n    used()\n}\n"), "f")
        assertTrue("_ = unused" in f && "_ = used" !in f, f)
    }

    @Test
    fun `unit lambdas return nothing and a labeled return is a plain return`(@TempDir dir: Path) {
        val f = body(go(dir, "private fun run(f: () -> Unit) { f() }\nprivate fun f() {\n    run lbl@{\n        if (true) return@lbl\n        println(1)\n    }\n    val g = lbl@{ x: Int -> if (x < 0) return@lbl 0; x * 2 }\n    println(g(1))\n}\n"), "f")
        assertTrue("run(func() {" in f && "\n\t\t\treturn\n" in f && "struct{}" !in f, f)
        assertTrue("return 0\n" in f && "return x * 2" in f, f)
    }

    @Test
    fun `unsupported lambda forms are reported with a position`(@TempDir dir: Path) {
        // a non-local return from an inline lambda is supported since S2-01 (Q49)
        val src = dir.resolve("nl.kt")
        Files.writeString(src, "private inline fun each(f: (Int) -> Unit) { f(1) }\nprivate fun f() {\n    each { return }\n}\n")
        val nonLocal = Driver.compile(listOf(src), dir.resolve("nl-out"), dir)
        assertTrue(nonLocal.ok, nonLocal.diagnostics.toString())
        val generic = diagnostics(dir, "private fun f() {\n    fun <T> id(x: T) = x\n    println(1)\n}\n")
        assertTrue(generic.any { "d.kt:2:" in it && "generic lambda or local function" in it }, generic.toString())
        // a lambda with a receiver is supported since S3-15 (golden dsl_builder)
        val withReceiver = dir.resolve("rcv.kt")
        Files.writeString(withReceiver, "private fun f() {\n    val g: Int.() -> Int = { this + 1 }\n    println(g(1))\n}\n")
        val rcv = Driver.compile(listOf(withReceiver), dir.resolve("rcv-out"), dir)
        assertTrue(rcv.ok, rcv.diagnostics.toString())
    }
}
