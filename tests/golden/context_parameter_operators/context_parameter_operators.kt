// P-810: operators, extensions and tailrec functions with context parameters.
class Log(val tag: String = "") { var n = 0; fun add(s: String) { n++; println("$tag$n $s") } }
data class V(val a: Int, val b: Int = 0)
context(l: Log) operator fun V.plus(o: V): V { l.add("+"); return V(a + o.a) }
context(l: Log) operator fun V.unaryMinus(): V { l.add("-"); return V(-a) }
context(l: Log) operator fun V.not(): Boolean { l.add("!"); return a == 0 }
context(l: Log) operator fun V.inc(): V { l.add("++"); return V(a + 1) }
context(l: Log) operator fun V.compareTo(o: V): Int { l.add("cmp"); return a - o.a }
context(l: Log) infix fun V.dot(o: V): Int { l.add("dot"); return a * o.a }
class Bag(val xs: MutableList<Int>)
context(l: Log) operator fun Bag.get(i: Int): Int { l.add("get$i"); return xs[i] }
context(l: Log) operator fun Bag.get(i: Int, j: Int): Int { l.add("get$i$j"); return xs[i] + xs[j] }
context(l: Log) operator fun Bag.set(i: Int, v: Int) { l.add("set$i$v"); xs[i] = v }
context(l: Log) operator fun Bag.contains(i: Int): Boolean { l.add("in"); return i in xs }
context(l: Log) operator fun Bag.iterator(): Iterator<Int> { l.add("it"); return xs.iterator() }
context(l: Log) operator fun Bag.plusAssign(i: Int) { l.add("+="); xs.add(i) }
context(l: Log) operator fun Bag.invoke(n: Int): Int { l.add("inv"); return n + xs.size }
context(l: Log) operator fun Bag.component1(): Int { l.add("c1"); return xs[0] }
context(l: Log) operator fun Bag.component2(): Int { l.add("c2"); return xs[1] }
class Cnt(val end: Int) { var i = 0 }
class Rng(val end: Int)
context(l: Log) operator fun Rng.iterator() = Cnt(end)
context(l: Log) operator fun Cnt.hasNext(): Boolean { l.add("has"); return i < end }
context(l: Log) operator fun Cnt.next(): Int { l.add("next"); return i++ }
class M(val x: Int) { context(l: Log) operator fun plus(o: M): M { l.add("M+"); return M(x + o.x) }; context(l: Log) operator fun get(i: Int): Int { l.add("Mget"); return x + i }
  context(l: Log) operator fun compareTo(o: M): Int = x - o.x; context(l: Log) operator fun contains(o: Int) = o == x
  context(l: Log) fun toString(p: String): String = l.tag + p + x
  context(l: Log) fun close() { l.add("close") } }
context(l: Log) fun <T> MutableList<T>.addLogged(x: T): Boolean { l.add("list"); return add(x) }
context(l: Log) fun <T> List<T>.firstLogged(p: (T) -> Boolean): T? { l.add("first"); return firstOrNull(p) }
context(l: Log) fun Int.up(): Int { l.add("up"); return this + 1 }
context(l: Log) fun Number.str(): String = l.tag + this
context(l: Log) fun String?.len(): Int = this?.length ?: -1
context(k: String) fun <V> Map<String, V>.here(): V? = this[k]
context(l: Log) tailrec fun count(n: Int, acc: Int = 0): Int = if (n == 0) { l.add("done"); acc } else count(n - 1, acc + n)
context(l: Log) tailrec fun switch(n: Int): Int = if (n == 0) l.n else context(Log("sw$n")) { n }.let { switch(it - 1) }
context(_: Log, k: Int) tailrec fun hidden(n: Int, acc: String = "") { if (n == 0) { contextOf<Log>().add(acc); return }; for (k in 0..k) print(k); hidden(n - 1, "$acc$k") }
context(l: Log) tailrec fun String.eat(): Int = if (isEmpty()) 0 else { l.add(this); drop(1).eat() }
fun main() = with(Log("o")) {
    println(V(1) + V(2)); println(-V(3)); println(!V(0)); var v = V(3); v += V(4); v++; ++v; println(v); println(v > V(1)); println(V(2) dot V(5))
    val b = Bag(mutableListOf(1, 2)); println(b[0]); println(b[0, 1]); b[1] = 5; b[1]++; --b[0]; println(b[0]++); println(b.xs); println(8 in b); println(3 !in b)
    for (x in b) println(x); b += 9; println(b(1)); val (p, q) = b; println("$p$q"); for (i in Rng(2)) println(i);
    println((M(1) + M(2)).x); println(M(3)[4]); println(M(1) < M(2)); println(4 in M(4)); println(M(1).toString("q")); M(2).close()
    val ml = mutableListOf(1); println(ml.addLogged(2)); println(ml); println(ml.firstLogged { it > 1 }); println(3.up().up()); println(2.5.str()); println(null.len()); println("abc".len())
    context("a") { println(mapOf("a" to 1).here()); println(mapOf<String, Int>().here() == null) }
    println("abc".eat()); with(2) { hidden(2) }
    println(count(1000)); println(switch(3))
    when { M(1) < M(5) -> println("lt") }; val w = when (7) { in b -> "in"; else -> "out" }; println(w)
}
