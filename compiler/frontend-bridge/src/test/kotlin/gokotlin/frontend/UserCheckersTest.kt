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
}
