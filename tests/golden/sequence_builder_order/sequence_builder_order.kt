// P-505: evaluation order around a `yield` and a helper with a result, blocks as values of a type alias, a `SequenceScope` of a wider element. One `finally` more than on the JVM runs at an early stop (`nested when try`).
typealias Gen<T> = suspend SequenceScope<T>.() -> Unit
suspend fun SequenceScope<Int>.ints(n: Int) { for (i in 1..n) yield(i) }
suspend fun SequenceScope<Int>.got(n: Int): Int { yield(n); return n * 2 }
suspend fun SequenceScope<Int>.may(n: Int): Int? { yield(n); return if (n > 0) n else null }
suspend inline fun SequenceScope<Int>.inl(n: Int) { yield(n); yield(n + 1) }
suspend fun SequenceScope<String>.names(vararg s: String) = s.forEach { yield(it) }
fun <T> mk(b: Gen<T> ): Sequence<T> = sequence(b)
inline fun <T> mk2(noinline b: Gen<T>) = sequence(b)
inline fun <T> mk3(crossinline b: suspend SequenceScope<T>.(Int) -> Unit) = sequence { b(1); b(2) }
fun <T> id(x: T) = x
fun dflt(b: Gen<Int> = { yield(1); yield(2) }) = sequence(b)
class Cell(var v: Int)
var glob = 0
fun side(s: String): Int { print("<$s>"); return s.length }
fun two(a: Int, b: Int, c: Int) = "$a-$b-$c"
fun <T> show(n: String, s: Sequence<T>) { print("$n ${s.toList()} "); println("${s.take(1).toList()} ${s.take(2).toList()}") }
suspend fun SequenceScope<Int>.vals(xs: List<Int>): Int { var t = 0; for (x in xs) { t += got(x) }; return t }
suspend fun <C : Comparable<C>> SequenceScope<C>.maxes(xs: List<C>) { var m: C? = null; for (x in xs) { val c = m; if (c == null || c < x) { m = x; yield(x) } } }

fun main() {
    show("wider", sequence<Any> { yield("a"); ints(2); val g = got(5); yield("g$g"); inl(8) })
    show("wider value", sequence<Any?> { val b: Gen<Any?> = { yield(7); yield(8) }; b(); yield(null) })
    show("wider number", sequence<Comparable<*>> { yield(1); yield("x") })
    show("alias", mk<Int> { yield(1); ints(2) }); show("mk2", mk2<Int> { yield(3) }); show("mk3", mk3<Int> { yield(it) }); show("dflt", dflt())
    val blocks = listOf<Gen<Int>>({ yield(1) }, { yield(2); yield(3) }); show("blocks", sequence { for (b in blocks) b(); blocks[0](); val l = blocks.last(); l() })
    val m = mapOf<String, Gen<Int>>("a" to { yield(1) }); show("map", sequence { val x = m["a"]; if (x != null) x() })
    show("template", sequence<Int> { println("t ${got(1)} ${got(2)}"); yield("${yield(3)}".length) })
    show("order", sequence<Int> { println(two(side("a"), got(1), side("ccc"))) })
    show("order var", sequence<Int> { var n = 1; fun bump(): Int { n++; return n }; println(two(n, got(bump()), n)); println(n + got(3) + n) })
    val c = Cell(1); val s = sequence<Int> { println(two(c.v, got(1), c.v)); val before = c.v; yield(9); println("$before ${c.v}") }; for (x in s) { c.v += 10 }; println(c.v)
    val s2 = sequence<Int> { println(two(glob, got(1), glob)); glob += got(2); println(glob) }; for (x in s2) { glob += 100 }; println(glob)
    show("compound", sequence<Int> { var t = 1; t += got(1); t *= got(2); val a = intArrayOf(1, 2, 3); a[got(0)] += got(1); println("$t ${a.toList()}"); val l = mutableListOf(1); l += got(3); println(l) })
    show("safe", sequence<Int> { val r = may(1)?.let { got(it) + 1 }; println(r); println(may(0)?.plus(1)); println(may(0) ?: got(4)); val z = may(0) ?: return@sequence; println(z) })
    show("elvis return", sequence<Int> { val r = may(2) ?: return@sequence; yield(r * 5) })
    show("when subject", sequence<Int> { when (got(1)) { 2 -> yield(20); in 3..9 -> yield(30); else -> yield(40) }; when { got(3) > 5 -> yield(50); got(4) > 1 -> yield(60) } })
    show("when is", sequence<Int> { val x: Any = got(1); when (x) { is Int -> yield(x + 1); is String -> yield(x.length) } })
    show("logic", sequence<Int> { if (got(1) > 5 && got(2) > 3) yield(70); if (got(3) > 5 || got(4) > 3) yield(71); val b = got(5) == 10 && got(6) == 12; yield(if (b) 1 else 0) })
    show("vals", sequence<Int> { yield(vals(listOf(1, 2, 3))) }); show("maxes", sequence<Int> { maxes(listOf(3, 1, 4, 1, 5)) }); show("maxes s", sequence<String> { maxes(listOf("b", "a", "c")) })
    show("let chain", sequence<Int> { listOf(1, 2, 3).map { got(it) }.filter { it > 2 }.forEachIndexed { i, x -> yield(i * x) } })
    show("sumOf", sequence<Int> { val t = listOf(1, 2).sumOf { got(it) }; yield(t); val f = listOf(1, 2, 3).firstOrNull { got(it) == 4 }; yield(f ?: 0); val any = listOf(1, 2, 3).any { got(it) == 4 }; yield(if (any) 1 else 0) })
    show("fold", sequence<Int> { yield(listOf(1, 2, 3).fold(0) { a, x -> a + got(x) }); val g = listOf(1, 2, 3).groupBy { got(it) % 4 }; yield(g.size) })
    show("build", sequence<Int> { val s = buildList { add(got(1)); yield(100); add(got(2)) }; yieldAll(s); val str = buildString { append(got(3)) }; yield(str.length) })
    show("nested when try", sequence<Int> { for (i in 0..3) { val r = try { if (i == 1) throw IllegalStateException("i") else if (i == 2) continue; got(i) } catch (e: IllegalStateException) { got(50) } finally { print("f$i ") }; yield(r) } })
    show("throw value", sequence<Int> { val n: Int? = null; val x = n ?: got(1); if (x == 2) { yield(n ?: return@sequence) }; yield(0) })
    show("do while", sequence { var i = 0; do { if (i == 1) continue; yield(i) } while (++i < 4) })
    show("label", sequence { var i = 0; l@ while (true) { i++; for (k in 1..3) { if (k == 2) continue@l; if (i == 3) break@l; yield(i * k) } } })
    show("inner lambda", sequence { val f = { x: Int -> x + 1 }; yield(f(1)); val r = listOf(3, 1).sortedBy { it }; yieldAll(r); fun loc(a: Int): Int { return a * 2 }
 yield(loc(4)) })
    println(id(sequence { yield(1) }).toList()); println(id<Gen<Int>> { yield(4) }.let { sequence(it) }.toList())
    println(sequence { ints(3) }.sum() + sequence { ints(3) }.max()); println(sequence { yield('a' to 1); yield('b' to 2) }.toList())
}
