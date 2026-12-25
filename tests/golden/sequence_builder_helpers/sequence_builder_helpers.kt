// P-505: functions on SequenceScope: recursion, members, generics, defaults, a result of their own; sequences as properties, of classes, inside each other.
interface Shape { val area: Int }
class Circle(override val area: Int) : Shape
data class P(val x: Int, val y: Int)
enum class Color { RED, GREEN }
@JvmInline value class Id(val n: Int)

val squares: Sequence<Int> = sequence { var i = 1; while (true) { yield(i * i); i++ } }
object Reg { val names = sequence { yield("a"); yield("b") }; val lazyNames by lazy { sequence { yield("l") }.toList() } }
open class Tree<K : Comparable<K>, V>(val key: K, val value: V, val left: Tree<K, V>? = null, val right: Tree<K, V>? = null) {
    private suspend fun SequenceScope<Pair<K, V>>.visit(t: Tree<K, V>?) { if (t == null) return; visit(t.left); yield(t.key to t.value); visit(t.right) }
    fun entries(): Sequence<Pair<K, V>> = sequence { visit(this@Tree) }
    open fun keys(): Sequence<K> = sequence { left?.let { yieldAll(it.keys()) }; yield(key); right?.let { yieldAll(it.keys()) } }
}
class Loud(k: Int) : Tree<Int, String>(k, "v$k") { override fun keys() = sequence { yield(-1); yieldAll(super.keys()) } }
suspend fun SequenceScope<String>.notNulls(vararg xs: String?) { for (x in xs) yield(x ?: continue) }
suspend fun SequenceScope<Int>.dflt(from: Int = 1, to: Int = from + 2) { for (i in from..to) yield(i) }
suspend infix fun SequenceScope<Int>.push(n: Int) { yield(n) }
suspend fun SequenceScope<String>.pair(n: Int): Pair<Int, String> { yield("p$n"); return n to "n$n" }
suspend fun SequenceScope<String>.maybe(n: Int): String? { yield("m$n"); return if (n > 1) "some" else null }
suspend fun SequenceScope<Int>.more(n: Int): Boolean { yield(n); return n < 3 }
suspend fun <T, R> SequenceScope<R>.mapped(xs: Iterable<T>, f: (T) -> R) { for (x in xs) yield(f(x)) }
suspend inline fun <T> SequenceScope<T>.each(xs: List<T>, crossinline before: suspend SequenceScope<T>.(T) -> Unit) { for (x in xs) { before(x); yield(x) } }
suspend fun SequenceScope<Int>.recur(n: Int): Int = if (n == 0) 0 else { yield(n); 1 + recur(n - 1) }
fun <T> interleave(a: Sequence<T>, b: List<T>): Sequence<T> = sequence { var i = 0; for (x in a) { yield(x); if (i < b.size) yield(b[i++]) } }
class Paged(private val pages: List<List<Int>>) { var asked = 0; private fun page(i: Int): List<Int> { asked++; return pages[i] }
    fun items() = sequence { for (i in pages.indices) { val p = page(i); if (p.isEmpty()) return@sequence; yieldAll(p) } } }
class Holder { var block: (suspend SequenceScope<Int>.() -> Unit)? = null; fun run(): List<Int> { val b = block ?: return emptyList(); return sequence(b).toList() } }
fun <T> show(n: String, s: Sequence<T>) = println("$n ${s.take(1).toList()} ${s.take(2).toList()} ${s.toList()}")

fun main() {
    println(squares.take(4).toList()); println(squares.first { it > 50 })
    println(Reg.names.toList()); println(Reg.lazyNames)
    val t = Tree("m", 1, Tree("a", 2), Tree("z", 3, Tree("x", 4)))
    show("entries", t.entries()); show("keys", t.keys()); show("loud", Loud(5).keys()); for ((k, v) in t.entries()) println("$k=$v")
    show("notNulls", sequence { notNulls("a", null, "b") })
    show("dflt", sequence { dflt(); dflt(5); dflt(to = 1) })
    show("infix", sequence { this push 4; push(5) })
    show("pair", sequence { val (n, s) = pair(3); yield("$n$s"); val p = pair(4); yield(p.second) })
    show("maybe", sequence { yield(maybe(1) ?: "none"); val m = maybe(2); if (m != null) yield(m); yield(maybe(1)?.length.toString()) })
    show("condition", sequence { var i = 0; while (more(i)) i++; do { i-- } while (more(i + 2)); if (more(1) && !more(5) || more(9)) yield(77) })
    show("mapped", sequence { mapped(listOf(1, 2)) { "s$it" }; mapped(listOf("q")) { it + it } })
    show("each", sequence { each(listOf(1, 2)) { yield(it * 100) } })
    show("recur", sequence { yield(recur(3)) })
    show("interleave", interleave(sequence { yield(1); yield(3); yield(5) }, listOf(2, 4)))
    val pg = Paged(listOf(listOf(1, 2), listOf(3), emptyList(), listOf(9))); println(pg.items().take(2).toList()); println(pg.asked); println(pg.items().toList()); println(pg.asked)
    val h = Holder(); println(h.run()); h.block = { yield(1); yield(2) }; println(h.run()); h.block = null; println(h.run())
    val shapes = sequence<Shape> { yield(Circle(2)); yieldAll(listOf(Circle(3))) }; println(shapes.sumOf { it.area })
    val anys: Sequence<Any> = sequence { yield(1); yield(Color.RED); yield(P(1, 2)); yield("s") }; println(anys.toList())
    show("data", sequence { for (x in 0..1) for (y in 0..1) yield(P(x, y)) })
    show("enum", sequence { yieldAll(Color.entries) }); show("value", sequence { yield(Id(3)); yield(Id(4)) }.map { it.n })
    show("double", sequence { yield(1.5); yield(2.0) }); show("long", sequence { yield(1L); yield(1L shl 40) }); show("char", sequence { for (c in "ab") yield(c) })
    show("lists", sequence { val acc = mutableListOf<Int>(); for (i in 1..3) { acc.add(i); yield(acc.toList()) } })
    show("lambdas", sequence { for (i in 1..2) yield({ i * 10 }) }.map { it() })
    show("nulls", sequence<String?> { yield(null); yield("x"); yieldAll(listOf(null)) })
    val m = mapOf("a" to 1); show("map", sequence { for ((k, v) in m) yield("$k$v"); m.forEach { (k, v) -> yield(k + v) } })
    var log = ""; val fin = sequence { try { yield(1); yield(2) } finally { log += "f" }; yield(3) }; println(fin.toList()); println(log)
    val it = sequence { val r = buildString { append("x") }; yield(r); }; println(it.toList())
    println(sequence { yieldAll(sequence { yieldAll(sequence { yield(1) }); yield(2) }); yield(3) }.toList())
    println(sequence { val inner = sequence { yield("i1"); yield("i2") }; for (x in inner) for (y in inner) yield(x + y) }.take(3).toList())
    println(sequenceOf(3, 1).flatMap { n -> sequence { repeat(n) { yield(n) } } }.toList())
    println(sequence { yield(3); yield(1); yield(2) }.sorted().toList()); println(sequence { yield(1); yield(1) }.distinct().count())
    println(sequence { yield("a"); yield("b") }.withIndex().map { (i, s) -> "$i$s" }.joinToString()); println(sequence { yield(1) }.chunked(2).toList())
    println(listOf(1, 2).map { sequence { yield(it); yield(it + 1) }.toList() })
    val f = { n: Int -> sequence { for (i in 0 until n) yield(i) } }; println(f(3).toList())
    println(generateSequence(1) { if (it < 3) it + 1 else null }.flatMap { a -> sequence { yield(a); yield(-a) } }.toList())
}
