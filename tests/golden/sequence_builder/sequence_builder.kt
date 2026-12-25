// P-505: `sequence { yield(x) }` is a Go push function: every place a `yield` can be in, an early end behind each element, a block that is a value.
class Box<T>(private val items: List<T>) {
    var count = 0
    suspend fun SequenceScope<T>.each(times: Int) {
        repeat(times) { for (x in items) { count++; yield(x) } }
    }
    fun seq(times: Int): Sequence<T> = sequence { each(times) }
}
interface Source { suspend fun SequenceScope<Int>.emitAll(n: Int): Boolean }
class Up : Source { override suspend fun SequenceScope<Int>.emitAll(n: Int): Boolean { for (i in 1..n) yield(i); return n > 2 } }
class Down : Source { override suspend fun SequenceScope<Int>.emitAll(n: Int): Boolean { for (i in n downTo 1) yield(i); return false } }

suspend fun <T> SequenceScope<T>.twice(x: T): T { yield(x); yield(x); return x }
suspend inline fun <T> SequenceScope<T>.around(a: T, b: T, body: () -> Unit) { yield(a); body(); yield(b) }
inline fun times(n: Int, f: (Int) -> Unit) { var i = 0; while (i < n) { f(i); i++ } }
suspend fun SequenceScope<Int>.boom(): Nothing { yield(99); throw IllegalStateException("boom") }
fun <T> show(u: T, s: String) = println("show ${u == null} $s")
class Count(var n: Int) : Iterator<Int> { override fun hasNext() = n > 0; override fun next(): Int { n--; return n } }
class Some(val n: Int) : Iterable<Int> { override fun iterator(): Iterator<Int> = Count(n) }
fun <T> shown(name: String, s: Sequence<T>) {
    println("$name: ${s.toList()} ${s.take(1).toList()} ${s.take(3).toList()} ${s.firstOrNull()} ${s.toList().size}")
}

fun <T> mine(n: Int, body: suspend SequenceScope<T>.(Int) -> Unit): Sequence<T> = sequence { for (i in 0 until n) body(i) }
fun main() {
    shown("labels", sequence { outer@ for (i in 1..4) { for (j in 1..4) { if (j == i) continue@outer; if (i == 4) break@outer; yield(i * 10 + j) } } })
    shown("when", sequence { for (i in 0..4) { val u = when (i) { 0 -> yield(100); 1 -> Unit; else -> yield(i) }; if (i == 2) println(u) } })
    shown("if value", sequence { val c = 3; val u: Any = if (c > 2) yield(1) else "no"; println(u); yield(2) })
    shown("elvis", sequence { val x: Int? = null; val y: Any = x ?: yield(7); println(y); val z = "a".toIntOrNull() ?: 5; yield(z) })
    shown("argument", sequence { show(yield(1), "s"); show(yield(2), "t") })
    shown("argument order", sequence { fun p(s: String): String { println("p $s"); return s }; println(p("a") + yield("m") + p("b")); yield("z") })
    shown("forEach", sequence { listOf(1, 2, 3).forEach { yield(it); yield(it * it) } })
    shown("forEach return", sequence { listOf(1, 2, 3).forEach { if (it == 2) return@forEach; yield(it) } })
    shown("repeat", sequence { repeat(3) { yield(it) } })
    shown("let", sequence { val n: Int? = 4; n?.let { yield(it); yield(it + 1) }; 5.let { yield(it) } })
    shown("run", sequence { val r = 1.run { yield(this); "r" }; println(r); yield(2) })
    shown("with", sequence { with(listOf(4, 5)) { yield(size); yield(first()) } })
    shown("also", sequence { val r = 3.also { yield(it) }; yield(r + 1) })
    shown("apply", sequence { val r = mutableListOf(1).apply { add(2); yield(size) }; yieldAll(r) })
    shown("map", sequence { val r = listOf(1, 2).map { yield(it); it * 10 }; yieldAll(r) })
    shown("filter chain", sequence { listOf(1, 2, 3, 4).filter { it % 2 == 0 }.map { it * 3 }.forEach { yield(it) } })
    shown("runCatching", sequence { val r = 7.runCatching { yield(this); if (true) error("x"); yield(2) }; yield(if (r.isFailure) 10 else 20) })
    shown("user inline", sequence { times(3) { if (it == 1) return@times; yield(it) } })
    shown("around", sequence { around(1, 9) { yield(5); yieldAll(listOf(6, 7)) } })
    shown("return@sequence", sequence { yield(1); if (listOf(1).size == 1) return@sequence; yield(2) })
    shown("return in forEach", sequence { listOf(1, 2, 3).forEach { if (it == 3) return@sequence; yield(it) } })
    shown("two results", sequence { val a = twice(1) + twice(2); yield(a) })
    shown("result args", sequence { println(listOf(twice("a"), twice("b"))) })
    shown("result unused", sequence { twice(8); twice(9) })
    shown("yieldAlls", sequence { yieldAll(listOf(1, 2)); yieldAll(emptyList<Int>()); yieldAll(sequenceOf(3)); yieldAll(generateSequence(4) { if (it < 6) it + 1 else null }); yieldAll(Count(2)); yieldAll(Some(3)); yieldAll(Some(2).iterator()) })
    shown("yieldAll range", sequence { yieldAll(1..3); yieldAll(3 downTo 1) })
    shown("yieldAll set", sequence { yieldAll(setOf(1)); yieldAll(mutableListOf(2)) })
    println(sequence { yield(0); yieldAll(generateSequence(1) { it + 1 }); println("never") }.take(5).toList())
    val b = Box(listOf("x", "y"))
    shown("member helper", b.seq(2)); println(b.count)
    for (s in listOf(Up(), Down())) shown("interface", sequence { with(s) { if (emitAll(3)) yield(0) } })
    try { shown("nothing", sequence { yield(1); boom() }) } catch (e: IllegalStateException) { println(e.message) }
    println(sequence { yield(1); boom() }.take(2).toList())
    println(sequence { boom() }.take(1).toList())
    var outer = 0
    val st = sequence { var inner = 0; while (inner < 2) { inner++; outer++; yield("$inner/$outer") } }
    println(st.toList()); println(st.toList())
    val block: suspend SequenceScope<Int>.() -> Unit = { yield(1); yield(2) }
    shown("block value", sequence(block))
    shown("block invoked", sequence { block(); block(this); yield(3) })
    val fn: suspend SequenceScope<Int>.(Int) -> String = { n -> yield(n); "got $n" }
    shown("function value result", sequence { println(fn(5)); println(fn(6)) })
    shown("own builder", mine(3) { yield(it * 2) })
    shown("local helper", sequence { suspend fun SequenceScope<Int>.down(n: Int) { if (n > 0) { yield(n); down(n - 1) } }; down(3) })
    println(sequence { yield(1); yield(null); yield(3) }.toList())
    println(sequence<Any> { yield(1); yield("a"); yieldAll(listOf(2.5)) }.toList())
    val it = sequence { yield(1); println("behind 1"); yield(2); println("behind 2") }
    for (x in it) println("got $x")
    println(it.zip(sequence { yield("a"); println("b?"); yield("b"); yield("c") }).toList())
    println(it.map { it * 2 }.filter { it > 2 }.toList())
    val `yield` = 5
    println(generateSequence(1) { if (it < 20) it + `yield` else null }.toList())
    println(mutableListOf(1, 2).asSequence().map { it + `yield` }.toList())
    println(sequence { yield(`yield`); val `yield` = 7; yield(`yield`) }.toList())
}
