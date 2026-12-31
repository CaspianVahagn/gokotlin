// P-864: the value class that holds null in generic classes, channels, flows, sequences, `Result` and comparisons.
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.*
import kotlinx.coroutines.flow.*
value class V(val xs: List<Int>?) : Comparable<V> { override fun compareTo(other: V) = (xs?.size ?: -1) - (other.xs?.size ?: -1) }
value class L(val v: Map<String, Int>?) { override fun toString() = "L" + v?.size; fun isNone() = v == null }
class Node<T>(val v: T, val next: Node<T>?) { fun has(x: T): Boolean = v == x || next?.has(x) == true }
interface Src<T> { fun next(): T?; val cur: T }
class LS : Src<L> { override fun next(): L? = L(null); override val cur = L(null) }
class LN : Src<L> { override fun next(): L? = null; override val cur = L(null) }
fun <T> drain(s: Src<T>): String { val n = s.next(); return "${n == null} ${s.cur == null} $n ${s.cur}" }
fun <T : Comparable<T>> mx(a: T, b: T) = if (a > b) a else b
fun <T> firstOr(xs: List<T>, d: T): T { for (x in xs) if (x != null) return x; return d }
fun <T> cnt(xs: List<T?>) = xs.count { it == null }
fun <A, B> pr(a: A, b: B) = Pair(a, b)
fun <T> eqN(a: T?, b: T?) = a == b
fun <T> hash(a: T) = a.hashCode()
fun main() = runBlocking {
    println(listOf(V(listOf(1)), V(null), V(listOf())).sorted()); println(mx(V(null), V(listOf()))); println(listOf(V(null), V(listOf(2))).max()); println(compareValues(V(null), null)); println(compareValues(null, V(null))); println(compareValues(V(null), V(null)))
    println(listOf(V(null), null).sortedWith(nullsFirst(naturalOrder<V>())))
    println(Node(L(null), Node(L(mapOf()), null)).has(L(null))); println(Node(L(mapOf()), null).has(L(null)))
    println(drain(LS())); println(drain(LN())); println(firstOr(listOf(L(null)), L(mapOf("a" to 1)))); println(cnt<L?>(listOf(L(null), null))); println(pr(L(null), null)); println(eqN(L(null), null)); println(eqN(L(null), L(null))); println(hash(L(null)))
    val ch = Channel<L>(3); ch.send(L(null)); ch.send(L(mapOf())); ch.close(); for (x in ch) println("$x ${x.isNone()}")
    val c2 = Channel<Any?>(3); c2.send(L(null)); c2.send(null); c2.close(); for (x in c2) println("$x ${x == null}")
    val c3 = Channel<L>(1); c3.send(L(null)); val r = c3.tryReceive(); println("${r.getOrNull()} ${r.getOrNull() == null} ${r.isSuccess}")
    println(async { L(null) }.await()); println(async<Any?> { L(null) }.await() == null)
    flow<Any?> { emit(L(null)); emit(null) }.collect { println("$it ${it == null}") }
    println(runCatching { L(null) }.getOrDefault(L(mapOf()))); println(Result.success(L(null)) == Result.success(L(null))); println(Result.success(L(null)) == Result.success(L(mapOf()))); println(runCatching<L> { error("x") }.getOrNull())
    println(sequenceOf(L(null), L(mapOf())).filter { it.isNone() }.toList()); println(generateSequence(V(null)) { if (it.xs == null) V(listOf()) else null }.toList()); println(sequence<Any?> { yield(L(null)); yield(null) }.map { it == null }.toList())
    val by = lazy<Any?> { L(null) }; println("${by.value} ${by.value == null}")
    val a = Array<Any?>(2) { L(null) }; println(a.map { it == null }); val d = ArrayDeque<L>(); d.addLast(L(null)); println(d.firstOrNull() == null); println(d.removeFirstOrNull()); println(d.removeFirstOrNull())
    val o = object : Any() { val q: Any? = L(null) }; println(o.q == null); var w: Any? = null; w = L(null); println(w == null); w = w ?: 5; println(w); println((w as L).isNone()); println(when (w) { null -> "null"; is L -> "is"; else -> "no" })
    println(listOf<Any?>(L(null)) == listOf<Any?>(null)); println(listOf<Any?>(null) == listOf<Any?>(L(null))); println(listOf(1 to L(null)).toMap()); println(listOf(L(null)).map { it to it.v }.unzip()); println(listOf(L(null), L(null)).chunked(1)); println(listOf(L(null)).associateBy { 1 }); println(listOf(listOf<L?>(L(null)), listOf(null)).flatten())
    println(listOf<L?>(null, L(null)).first { it != null }); println(listOf<Any?>(null, L(null)).filterIsInstance<L>()); println(listOf(L(null)).reduceOrNull { a, _ -> a }); println(listOf(V(null)).minOrNull()); println(listOf<V>().minOrNull()); println(listOf(V(null)).maxByOrNull { 1 }); println(linkedMapOf(1 to L(null))); println(linkedMapOf(1 to L(null))[1] == null)
}
