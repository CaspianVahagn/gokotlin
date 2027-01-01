// P-874: a `Lazy` as a value: the text that it has no value yet or that of the value, without computing it, `isInitialized()`, a `Lazy<Shape>` made of a `Lazy<Sq>`
class Holder(val id: Int) {
    val l: Lazy<Int> = lazy { println("init $id"); id * 2 }
    val v by l
}
data class D(val l: Lazy<String>)
class P(val n: Int) { override fun toString() = "P$n" }
interface Sh
class Sq(val n: Int) : Sh { override fun toString() = "Sq$n" }
fun show(a: Any?) = println("any $a")
fun <T> gen(t: T) = println("gen $t")
fun wide(l: Lazy<Sh>) { println(l.isInitialized()); println(l); println(l.value); println(l); println(l.isInitialized()) }
val top = lazy { 5 }
fun main() {
    val l = lazy { 5 }
    println(l)
    println("$l")
    println(l.toString())
    println("a" + l)
    show(l)
    gen(l)
    println(listOf(l))
    println(l.isInitialized())
    println(l.value)
    println(l.isInitialized())
    println(l); println("$l"); println(l.toString()); show(l); gen(l); println(listOf(l)); println(mapOf(1 to l)); println(Pair(l, 1)); println(D(lazy { "x" }))
    val h = Holder(3)
    println(h.l); println(h.v); println(h.l)
    val n: Lazy<Int>? = null
    println(n); println("n=$n"); println(n?.value); println(n == null); println(n.toString()); show(n); println(n?.isInitialized())
    val m: Lazy<Int>? = l
    println(m); println(m?.value); println(m == null); println(m.toString()); show(m); println(m?.isInitialized())
    val p = lazy { P(2) }
    println(p); p.value; println(p)
    val q = lazy<P?> { null }
    println(q); println(q.value); println(q); println(q.toString())
    val i = lazy<Int?> { 4 }
    println(i); println(i.value); println(i)
    val s = lazy { listOf("a", "b") }
    println(s); println(s.value); println(s)
    val u = lazy { println("unit") }
    println(u); u.value; println(u)
    val sq = lazy { Sq(4) }
    wide(sq); println(sq)
    val sq2 = lazy { Sq(5) }
    sq2.value
    wide(sq2)
    println(lazy(LazyThreadSafetyMode.NONE) { 1 }); println(lazy(LazyThreadSafetyMode.PUBLICATION) { 1.5 }.also { it.value })
    val d = lazy { 2.0 }; d.value; println(d); val c = lazy { 'c' }; c.value; println(c); val b = lazy { 3.toByte() }; b.value; println(b)
    val f = lazy { 1.5f }; f.value; println(f); val ll = lazy { lazy { 3 } }; println(ll); ll.value; println(ll); ll.value.value; println(ll)
    println(top); println(top.value); println("$top")
    val bad = lazy<Int> { throw IllegalStateException("no") }
    try { bad.value } catch (e: Exception) { println(e.message) }
    println(bad); println(bad.isInitialized())
    val st = buildString { append(l); append(top as Any) }
    println(st)
    println(l == l); println(l == top); println(l === l); println((l as Any) == l)
    println(listOf(l, null)); println(String.format("%s", l))
    println(l.hashCode() == l.hashCode())
}
