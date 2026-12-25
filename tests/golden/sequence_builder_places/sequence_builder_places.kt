// P-505: a `yield` in loop conditions and bounds, tailrec, inline reified and generic helpers, helpers of interfaces, objects and abstract classes, captured variables, `runBlocking` in a block.
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay

suspend fun SequenceScope<Int>.got(n: Int): Int { yield(n); return n * 2 }
suspend fun SequenceScope<Int>.ends() { yield(1) }
tailrec suspend fun SequenceScope<Int>.down(n: Int) { if (n > 0) { yield(n); down(n - 1) } }
tailrec suspend fun SequenceScope<Int>.downv(n: Int, acc: Int): Int { if (n == 0) return acc; yield(n); return downv(n - 1, acc + n) }
suspend infix fun SequenceScope<Int>.send(n: Int) { yield(n) }
suspend inline fun <reified R> SequenceScope<R>.only(xs: List<Any>) { for (x in xs) if (x is R) yield(x) }
interface Gen { suspend fun SequenceScope<Int>.gen(n: Int) }
interface Val { suspend fun SequenceScope<Int>.v(): Any }
class V1 : Val { override suspend fun SequenceScope<Int>.v(): Any { yield(1); return 5 } }
class V2 : Val { override suspend fun SequenceScope<Int>.v(): Any { yield(2); return "five" } }
class Name(val n: String) : AutoCloseable { override fun close() { } }
object Help { suspend fun SequenceScope<Int>.obj(n: Int) { yield(n); yield(n + 1) } }
class WithC { private suspend fun SequenceScope<Int>.priv() { yield(42) }; fun s() = sequence { priv(); ends() } }
enum class Color { RED, BLUE }
@JvmInline value class Id(val v: Int)
fun opt(xs: List<Int?>): Sequence<Int?> = sequence { for (x in xs) { yield(x); yield(null) } }
fun <T> show(n: String, s: Sequence<T>) { println("$n ${s.toList()} ${s.take(1).toList()} ${s.take(2).toList()}") }
class Holder(val xs: List<Int>, val s: Sequence<Int> = sequence { yieldAll(xs); yield(xs.size) }) { val t: Sequence<Int>; init { t = sequence { yield(xs.size); s.forEach { yield(it) } } } }
abstract class Walker { abstract suspend fun SequenceScope<String>.step(d: Int); fun all() = sequence { step(0); step(1) } }
class W1 : Walker() { override suspend fun SequenceScope<String>.step(d: Int) { if (d < 3) { yield("w$d"); step(d + 1) } } }
suspend fun <T, R> SequenceScope<R>.mapped(xs: Iterable<T>, f: (T) -> R) { for (x in xs) yield(f(x)) }
suspend fun SequenceScope<Int>.maybe(n: Int): String? { if (n < 0) return null; yield(n); return if (n == 0) null else "m$n" }

fun main() {
    show("while cond", sequence<Int> { var i = 0; while (got(i) < 6) i++; yield(i) })
    show("do cond", sequence<Int> { var i = 5; do { i-- } while (got(i) > 6); yield(-i) })
    show("while and", sequence<Int> { var i = 0; while (i < 3 && got(i) < 100) { if (i == 1) { i += 5; continue }; i++ } })
    show("for bound", sequence<Int> { for (i in 0 until got(1)) yield(i * 10); for (i in got(3) downTo 5) yield(i) })
    show("for in", sequence { for (x in listOf(got(1), got(2)).map { it + 1 }) yield(x) })
    show("inc", sequence { var n = 0; yield(n++); yield(++n); yield(n--); yield(n) })
    show("tailrec", sequence { down(3) }); show("tailrec value", sequence { yield(downv(3, 0) * 100) }); println(sequence { down(100000) }.count())
    show("infix", sequence { this send 4; this.send(5) })
    show("only", sequence { only<String>(listOf(1, "a", 2.0, "b")) })
    show("fun interface", sequence { val g = object : Gen { override suspend fun SequenceScope<Int>.gen(n: Int) { yield(n); yield(n * n) } }; with(g) { gen(3); gen(4) } })
    for (v in listOf<Val>(V1(), V2())) show("covariant", sequence { with(v) { println(v()) } })
    show("object", sequence { with(Help) { obj(1) } }); show("companion", WithC().s())
    show("enum", sequence { yieldAll(Color.entries); yield(Color.RED) }); show("value class", sequence { yield(Id(1)); yield(Id(2)) })
    show("opt int", opt(listOf(1, 2))); show("opt null", opt(listOf(null, 1)))
    show("functions", sequence<(Int) -> Int> { yield { it + 1 }; yield { x -> x * 3 } }.map { it(4) })
    println(sequence { yield(Unit); yield(Unit) }.count())
    show("holder", Holder(listOf(3, 4)).t); show("walker", W1().all())
    show("mapped", sequence { mapped(listOf(1, 2)) { "<$it>" }; mapped(listOf("q")) { it + it } })
    show("maybe", sequence { println(maybe(0)); println(maybe(1)?.length); println(maybe(-1) ?: "none"); val s: String = maybe(3) ?: return@sequence; yield(s.length) })
    val ss = (1..3).map { i -> sequence { yield(i); yield(i * 2) } }; for (s in ss) show("captured", s)
    val fs = mutableListOf<Sequence<Int>>(); for (i in 1..3) { var c = i; fs.add(sequence { c++; yield(c) }) }; println(fs.map { it.toList() }); println(fs.map { it.toList() })
    show("runBlocking", sequence { yield(runBlocking { delay(1); 5 }); yield(6) })
    show("lazy", sequence { val lx = lazy { println("lazy"); 7 }; yield(1); yield(lx.value); yield(lx.value) })
    show("local class", sequence { class P(val a: Int) { fun twice() = a * 2 }; val p = P(4); yield(p.a); yield(p.twice()); val o = object { val z = 9 }; yield(o.z) })
    show("destructure", sequence { val (a, b) = Pair(got(1), got(2)); yield(a + b); for ((k, v) in listOf(1 to 2)) yield(k + v) })
    show("lateinit", sequence { var s: String? = null; yield("a"); s = "x"; yield(s); val l = s.length; yield("$l") })
    show("map views", sequence { val m = mapOf(1 to 2); yieldAll(m.keys); yieldAll(m.values); yieldAll(m.entries.map { it.key }) })
    show("many", sequence { yieldAll(sequenceOf(1, 2)); yieldAll(sequence { yield(3); ends() }); yieldAll(listOf(4).asSequence().filter { it > 3 }) })
    fun fib() = sequence { var a = 0; var b = 1; while (true) { yield(a); val c = a + b; a = b; b = c } }
    println(fib().take(10).toList()); println(fib().first { it > 50 }); println(fib().zip(fib().drop(1)).take(3).toList()); println(fib().takeWhile { it < 10 }.sum())
    println(fib().chunked(2).take(2).toList()); println(fib().chunked(3).first())
}
