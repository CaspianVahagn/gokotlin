// P-505: overloaded and `@Throws` helpers, `yieldAll` of every source, sequences of members, objects and top level properties, a consumer in a coroutine and in a `flow`.
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList

suspend fun SequenceScope<Int>.twice(n: Int) { yield(n); yield(n) }
suspend fun SequenceScope<Int>.twice(n: String) { yield(n.length); yield(n.length) }
suspend fun SequenceScope<String>.twice(n: Double) { yield("$n") }
fun twice(n: Int) = n * 2
@Throws(IllegalStateException::class) suspend fun SequenceScope<Int>.risky(n: Int): Int { yield(n); if (n > 1) throw IllegalStateException("risky $n"); return n + 1 }
class Acc { val xs = mutableListOf<Int>(); fun seq() = sequence { yieldAll(xs); yieldAll(xs.toList()); val c: Collection<Int> = xs; yieldAll(c); val w: Iterable<Int> = xs; yieldAll(w); yieldAll(xs.asSequence().map { it * 10 }) } }
class Count(val n: Int) : Iterable<Int> { override fun iterator() = object : Iterator<Int> { var i = 0; override fun hasNext() = i < n; override fun next() = i++ } }
interface Shape { val a: Int }
class Sq(override val a: Int) : Shape { override fun toString() = "Sq$a" }
fun shapes(): Sequence<Shape> = sequence { yield(Sq(1)); val l = listOf(Sq(2), Sq(3)); yieldAll(l); yieldAll(sequenceOf(Sq(4))) }
fun asAny(): Sequence<Any> = sequence { yield(1); yield(2) }
fun <T> show(n: String, s: Sequence<T>) { println("$n ${s.toList()} ${s.take(1).toList()} ${s.take(2).toList()} ${s.firstOrNull()}") }
fun tryIt(n: String, f: () -> Unit) { try { f() } catch (e: Exception) { println("$n: ${e.message}") } }
sealed class T2 { class Leaf(val v: Int) : T2(); class Node(val l: T2, val r: T2) : T2() }
fun T2.walk(): Sequence<Int> = sequence { when (val t = this@walk) { is T2.Leaf -> yield(t.v); is T2.Node -> { yieldAll(t.l.walk()); yieldAll(t.r.walk()) } } }
object Obj { val s = sequence { yield(1); yield(base) }; var base = 7 }
val top = sequence { var i = 0; while (true) yield(i++) }
enum class E { A, B; fun seq() = sequence { yield(name); yield("$ordinal") } }

fun main() {
    show("overload", sequence { twice(1); twice("abc"); yield(twice(5)) }); show("over2", sequence<String> { twice(1.5) })
    tryIt("risky") { println(sequence { yield(risky(1)); yield(risky(2)); yield(3) }.toList()) }
    val a = Acc(); val s = a.seq(); show("acc empty", s); a.xs.add(1); a.xs.add(2); show("acc", s)
    show("iterable", sequence { yieldAll(Count(3)); yieldAll(Count(2).iterator()); yieldAll(Count(0)) })
    show("shapes", shapes()); show("any", asAny()); println(shapes().sumOf { it.a })
    show("walk", T2.Node(T2.Node(T2.Leaf(1), T2.Leaf(2)), T2.Leaf(3)).walk())
    show("obj", Obj.s); println(top.drop(5).take(3).toList()); println(top.first { it > 10 }); show("enum", E.B.seq())
    show("nullable", sequence { yield(null); yield(1); val n: Int? = null; yield(n) }); show("chars", sequence { for (c in "abc") yield(c); yieldAll("de".toList()) })
    show("nested seq", sequence { yield(sequence { yield(1); yield(2) }) }.flatMap { it }); show("this", sequence { this@sequence.yield(1); with(5) { yield(this) }; 3.run { twice(this) } })
    show("map entries", sequence { for ((k, v) in mapOf("a" to 1)) { yield("$k$v") } }); show("ranges", sequence { yieldAll(1..3); yieldAll(listOf(9, 8).reversed()); yieldAll((1..2).map { it * 2 }) })
    show("arr", sequence { yieldAll(intArrayOf(1, 2).toList()); yieldAll(arrayOf(3, 4).asSequence()) }); show("gen", sequence { yieldAll(generateSequence(1) { if (it < 4) it + 1 else null }) })
    println(top.zip(shapes()).toList()); println(sequence { yield(3); yield(1) }.sorted().toList()); for ((i, x) in sequence { yield("p"); yield("q") }.withIndex()) println("$i$x")
    show("ops", sequence { yield(1); yield(1); yield(2) }.distinct().filter { it > 0 }.map { it + 1 }); println(sequence { yieldAll(top) }.takeWhile { it < 4 }.joinToString())
    runBlocking {
        val e = sequence { for (i in 1..3) { println("make $i"); yield(i) } }
        for (x in e) { if (x == 1) launch { println("other") }.join(); delay(1); println("got $x"); if (x == 2) break }
        println(flow { for (x in e) { emit(x) } }.take(2).toList()); println(flow { e.forEach { emit(it) } }.map { it * 2 }.toList())
    }
}
