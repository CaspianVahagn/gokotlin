package gokotlin.frontend

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/** P-514: the checkers that gokotlin runs next to the frontend's own; the texts are in the goldens `tailrec_*`, `value_class_read_by_name`, `value_class_typed_equals`. */
class UserCheckersTest {
    @TempDir
    lateinit var dir: Path

    private val prelude = "value class V(val a: Int, val b: Int) { operator fun component1() = a; operator fun component2() = b }\ndata class J(val a: Int)\ndata class D(val a: Int, val b: Int)\n"

    private fun found(code: String): List<String> {
        val f = dir.resolve("a.kt").also { it.writeText(prelude + code + "\n") }
        return FrontendBridge.analyze(listOf(f), FrontendOptions(root = dir)).diagnostics.map { "${it.line - 3}:${it.col} ${it.id}" }
    }

    @Test
    fun `names at another position than their property`() {
        assertEquals(listOf("1:20 VALUE_CLASS_READ_BY_NAME"), found("fun f(v: V) { val (b, a) = v; println(a + b) }"))
        assertEquals(listOf("1:27 VALUE_CLASS_READ_BY_NAME"), found("fun f(v: List<V>) { for ((b) in v) println(b) }"))
        assertEquals(listOf("1:26 VALUE_CLASS_READ_BY_NAME"), found("fun f(v: V?) = v?.let { (`b`, a) -> a + b }"))
        assertEquals(emptyList<String>(), found("fun f(v: V) { val (a, b) = v; println(a + b) }\nfun g(v: V) { (val b, val a) = v; println(a + b) }\nfun h(v: V) { val [b, a] = v; println(a + b) }"))
    }

    @Test
    fun `by position is never reported`() = assertEquals(emptyList<String>(), found("fun f(d: D, j: J) { val (b, a) = d; val (x) = j; val (q, p) = 1 to 2; println(a + b + x + p + q) }"))

    @Test
    fun `Suppress works as for the frontend's own warnings`() {
        assertEquals(emptyList<String>(), found("@Suppress(\"VALUE_CLASS_READ_BY_NAME\", \"NO_TAIL_CALLS_FOUND\") tailrec fun f(v: V): Int { val (b, a) = v; return a + b }"))
    }

    /** P-817; whether the loop is slower for each of these is counted by the goldens `tailrec_allocates` and `tailrec_allocates_silent`. */
    @Test
    fun `a new value in each round of a tailrec function`() {
        val f = "tailrec fun f(n: Int, d: D): Int = if (n == 0) d.a else"
        assertEquals(listOf("1:66 TAILREC_ALLOCATES"), found("$f f(n - 1, D(n, n))"))
        assertEquals(listOf("1:63 TAILREC_ALLOCATES"), found("$f f(d = D(n, n), n = n - 1)"))
        // one for each parameter, at its first call
        assertEquals(listOf("2:16 TAILREC_ALLOCATES"), found("$f if (n > 5) f(\n    n - 1, d = D(n, n)) else f(n - 1, D(n, 1))"))
        assertEquals(listOf("2:10 TAILREC_ALLOCATES", "2:19 TAILREC_ALLOCATES"), found("tailrec fun f(n: Int, a: D, b: Int?): Int = if (n == 0) a.a + (b ?: 0) else f(\n  n - 1, D(n, n), n)"))
        assertEquals(emptyList<String>(), found("@Suppress(\"TAILREC_ALLOCATES\") $f f(n - 1, D(n, n))"))
        assertEquals(emptyList<String>(), found("tailrec fun f(n: Int, d: D): D = if (n == 0) d else f(n - 1, D(n, n))"))
        assertEquals(emptyList<String>(), found("fun f(n: Int, d: D): Int = if (n == 0) d.a else f(n - 1, D(n, n))"))
    }

    @Test
    fun `the annotations of kotlin jvm have no effect`() {
        fun at(code: String) = found(code).map { it.removeSuffix(" JVM_ANNOTATION_WITHOUT_EFFECT") }
        assertEquals(listOf("1:1"), at("@JvmInline value class W(val x: Int)"))
        assertEquals(listOf("1:1", "2:1"), at("@kotlin.jvm.JvmInline value class W(val x: Int, val y: Int)\n@JvmName(\"g\") fun f() = 1"))
        assertEquals(listOf("1:9", "1:31"), at("class C(@JvmField val x: Int, @get:JvmName(\"y1\") val y: Int)"))
        assertEquals(emptyList<String>(), at("@Suppress(\"JVM_ANNOTATION_WITHOUT_EFFECT\") object O { @JvmStatic fun f() = 1 }"))
        // for the other two warnings it is a value class like any other
        assertEquals(listOf("1:1 JVM_ANNOTATION_WITHOUT_EFFECT", "1:56 TYPED_EQUALS_NOT_USED"), found("@JvmInline value class W(val x: Int, val y: Int) { fun equals(o: W) = true }"))
    }

    @Test
    fun `the header of a library is not checked`() {
        val header = dir.resolve("Lib.kt.header").also { it.writeText("@file:gokotlin.internal.GoHeader\npackage lib\n\n@JvmInline value class W(val x: Int)\n") }
        val app = dir.resolve("App.kt").also { it.writeText("package app\n\nimport lib.*\n\nfun f(w: W) = w.x\n") }
        assertEquals(emptyList<String>(), FrontendBridge.analyze(listOf(app), FrontendOptions(root = dir, libraryHeaders = listOf(header))).diagnostics.map { it.render() })
    }

    @Test
    fun `a typed equals next to an overridden one is fine`() {
        assertEquals(listOf("1:33 TYPED_EQUALS_NOT_USED"), found("value class T(val x: Int) { fun equals(o: T) = true }"))
        assertEquals(emptyList<String>(), found("value class T(val x: Int) { fun equals(o: T) = true; override fun equals(other: Any?) = other is T && equals(other); override fun hashCode() = 1 }"))
        assertEquals(emptyList<String>(), found("value class T(val x: Int) { fun equals(o: String) = true }\nclass C { fun equals(o: C) = true }"))
    }

    /** The columns of the warnings about a 32-bit `Int` in each of [bodies], a line in a function with `h`, `r`, `n`, `v`, `xs` and `s`: all in one file, an analysis takes a second. */
    private fun width(vararg bodies: String): Map<String, List<Int>> {
        val head = { i: Int -> "fun f$i(n: Int, v: Long, xs: List<Int>, s: String): Any? { var h = n; var r = n; " }
        val all = found(bodies.withIndex().joinToString("\n") { (i, b) -> head(i) + b + "; return h + r }" }).groupBy { it.substringBefore(':').toInt() - 1 }
        return bodies.withIndex().associate { (i, b) ->
            b to all[i].orEmpty().filter { "INT_HAS_64_BITS" in it }.map { it.substringAfter(':').substringBefore(' ').toInt() - head(i).length }
        }
    }

    private fun reported(vararg bodies: String, at: List<Int>? = null) = assertEquals(bodies.associateWith { at ?: listOf(1) }, width(*bodies).let { all -> if (at != null) all else all.mapValues { (_, w) -> w.map { 1 } } })

    private fun silent(vararg bodies: String) = assertEquals(bodies.associateWith { emptyList<Int>() }, width(*bodies))

    @Test
    fun `a variable multiplied by the factor of a hash in a loop`() { // P-794
        val values = arrayOf("h * 31 + c.code", "31 * h + c.code", "(h + c.code) * 31", "(h xor c.code) * 16777619", "h * 33 - c.code", "h * -31 + 1", "h * 1664525 + 1013904223", "(h shl 5) - h + c.code", "c.code + (h shl 6) + (h shl 16) - h", "(h * 31 + 1) * 31 + c.code")
        reported(*values.map { "for (c in s) h = $it" }.toTypedArray(), at = listOf(14))
        reported("while (h < 9) h = h * 31 + 1", "do { h *= 31 } while (h < 9)", "repeat(9) { h = h * 31 + it }", "for (i in 0..3) for (j in 0..3) { h = h * 31 + j }", "class K { var k = 1; fun add(x: Int) { this.k = k * 31 + x } }", "class K { var k = 1; fun add(x: Int) { k *= 31 } }", "class K(var k: Int); val a = K(1); for (x in xs) a.k = a.k * 31 + x")
        reported("println(s.fold(0) { a, c -> a * 31 + c.code })", "println(xs.foldIndexed(7) { i, a, x -> println(i); a * 31 + x })", "println(xs.reduce { a, x -> x + 31 * a })", "println(xs.foldRight(0) { x, a -> a * 31 + x })")
    }

    @Test
    fun `factorials powers digits and bounded products are silent`() { // P-794
        val values = arrayOf("h * n", "h * h", "h * r + 1", "h * 10 + (c - '0')", "h * 16 + 1", "h * 1024", "h * 3", "h * 7 + 1", "h * 25", "h * 45 + 1", "h * 85 + 1", "r * 31 + h", "(h * 31 + 1) % 1000003", "h * 103 / 100", "(h * 31 + 1) and 0xFFFF", "(h * 31 + 1) shl 32 shr 32", "(h shl 1) + h", "(h shl 8) + c.code", "h + c.code * 31")
        silent(*values.map { "for (c in s) h = $it" }.toTypedArray())
        silent("h = h * 31 + n; h = h * 31 + r", "for (x in xs) { var k = x; k = k * 31 + n; h += k }", "for (x in xs) { h = h * 31 + x; h %= 1000003 }", "for (x in xs) { h = h * 31 + x; h = h and 0xFFFF }",
            "for (x in xs) { var l = 1L; l = l * 31 + x; println(l) }", "var l = 1L; for (x in xs) l = l * 31 + x", "var u = 1u; for (x in xs) u = u * 31u", "println(xs.fold(0) { a, x -> a + x * 31 })", "println(xs.fold(0) { a, x -> a * 10 + x })",
            "println(xs.fold(0L) { a, x -> a * 31 + x })", "class K(var k: Int); val a = K(1); val b = K(2); for (x in xs) a.k = b.k * 31 + x", "println(xs.map { it * 31 })")
    }

    @Test
    fun `big factors, mixes and rotations`() { // P-794
        reported("println(n * 1103515245 + 12345)", "println(n * -1640531527)", "println(n * 0x9E3779B9.toInt())", "println(n * 0xcc9e2d51.toInt() * 461845907)", "println(n xor (n shl 13))", "println((n shl 13) xor n)", "println((n shl 13) or (n ushr 19))",
            "println((n ushr 7) or (n shl 25))", "println((n shl r) or (n ushr (32 - r)))", "println((v xor (v ushr 32)).toInt())", "println((v xor (v shr 32)).toInt())", "println((v xor (v ushr 32)).toInt() % 16)", at = listOf(9))
        reported("println((n xor (n ushr 16)) % xs.size)", "println((n xor (n ushr 16)) and 0x7fffffff)", at = listOf(10))
        reported("println((n * 1103515245) ushr 16)", "println((n * 1103515245).toLong())")
        reported("println(n xor (n ushr 16))", "println(n xor (n ushr 20) xor (n ushr 12))", "println(n xor ((n ushr 20) xor (n ushr 12)))", at = listOf(9))
        val quiet = arrayOf("n * 1000000", "n * 0xFFFFFF", "n * 0x01010101", "(n * 1103515245 + 12345) and 0x7fffffff", "(n * 1103515245) % 1000", "(n * 1103515245).toByte()", "2 * 16777619", "n xor (n ushr 1)", "n xor (n shr 16)", "n xor (r ushr 16)", "n or (n ushr 16)",
            "n xor (n shl r)", "(n xor (n ushr 16)) and 1023", "(n xor (n ushr 16)) and (r - 1)", "(n xor (n shl 6)) % 16777216", "(n xor (n ushr 5)) % 16777216", "(n xor (n shl 13)) and 0x7fffffff", "(n shl 16) or (n ushr 8)", "(n shl 16) or (r ushr 16)", "(n shl 32) or r", "(n shl 4) or (n ushr 60)", "v xor (v ushr 32)", "(v ushr 32).toInt()", "v.toInt()", "v * 1103515245 + 12345", "v xor (v ushr 16)", "(v shl 13) or (v ushr 51)")
        silent(*quiet.map { "println($it)" }.toTypedArray())
    }

    @Test
    fun `a constant shifted by 32 or more`() { // P-794
        val constants = "val j3 = 3; val j33 = 33; "
        reported(*listOf("1 shl 33", "1 shl 32", "1 shl -1", "j3 shl 33", "1 shl j33", "0xFF shl 40", "-1 ushr 32").map { "${constants}println($it)" }.toTypedArray(), at = listOf(constants.length + 9))
        silent(*listOf("1 shl 31", "1 shl n", "n shl 33", "n shr 32", "n ushr 48", "1L shl 33", "1 shl 32 shr 32", "n shl 32 ushr 48", "1 shl 64", "0 shl 33", "-1 shr 40", "1uL shl 40").map { "println($it)" }.toTypedArray())
    }

    @Test
    fun `an overridden hashCode is silent and Suppress works for the width of Int`() { // P-794
        val body = "var h = 1; for (x in xs) h = h * 31 + x; return (h xor (h ushr 16)) * 1103515245"
        val code = "class A(val xs: List<Int>) { override fun hashCode(): Int { $body }; override fun equals(other: Any?) = this === other }\nclass B(val xs: List<Int>) { fun hash(): Int { $body } }\n" +
            "@Suppress(\"INT_HAS_64_BITS\") class C(val xs: List<Int>) { fun hash(): Int { $body } }\nfun g() { @Suppress(\"INT_HAS_64_BITS\") val x = 1 shl 33; println(x) }"
        assertEquals(List(3) { "2 INT_HAS_64_BITS" }, found(code).map { it.substringBefore(':') + " " + it.substringAfter(' ') })
    }
}
