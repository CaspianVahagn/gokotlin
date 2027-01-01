// P-878: `lazyOf(x)`: a Lazy that has its value from the start
interface Sh
class Sq(val n: Int) : Sh { override fun toString() = "Sq$n" }
class P(val n: Int) { override fun toString(): String { println("text $n"); return "P$n" } }
data class D(val l: Lazy<String>)
enum class E { A, B }
@JvmInline value class Id(val n: Int)
val top by lazyOf("top")
val topLazy = lazyOf(load(1))
val topWide: Lazy<Any> = lazyOf(1)
fun load(n: Int): Int { println("load $n"); return n }
class Holder(x: Int) {
    val a by lazyOf(x * 2)
    val b: Any by lazyOf(x)
    val c: String? by lazyOf(null)
    private val d: Sh by lazyOf(Sq(x))
    val e: Lazy<Int> = lazyOf(load(x))
    fun d() = d
}
class WithCompanion { companion object { val c by lazyOf(load(7)); val plain = lazyOf(8) } }
object O { val o by lazyOf(listOf(1, 2)) }
fun <T> gen(x: T): Lazy<T> = lazyOf(x)
fun wide(l: Lazy<Sh>) { println("${l.isInitialized()} $l ${l.value}") }
fun show(a: Any?) = println("any $a")
fun def(l: Lazy<Int> = lazyOf(9)) = l.value
fun all(vararg l: Lazy<Int>) = l.sumOf { it.value }
fun either(b: Boolean): Lazy<Int> = if (b) lazyOf(1) else lazy { println("run"); 2 }
inline fun <reified T> inl(x: T) = lazyOf(x)
fun main() {
    val l = lazyOf(3)
    println(l.isInitialized()); println(l); println("$l"); println(l.toString()); println(l.value); println(l.value + 1)
    show(l); println(listOf(l)); println(Pair(l, 1)); println(mapOf(1 to l)); println(D(lazyOf("x")))
    println(top); println(topLazy); println(topWide); println(topWide.value is Int); println(topWide.value)
    val h = Holder(4)
    println(h.a); println(h.b); println(h.c); println(h.d()); println(h.e)
    println(WithCompanion.c); println(WithCompanion.plain.value); println(O.o)
    val w: Lazy<Any> = lazyOf(1); println(w); println(w.value == 1); println(w.isInitialized())
    val wn: Lazy<Any?> = lazyOf(null); println(wn); println(wn.value == null)
    val n = lazyOf(null); println(n); println(n.value); println(n.value == null); println(n.isInitialized())
    val ns = lazyOf<String?>(null); println(ns); println(ns.value == null); println(ns.value ?: "none")
    val ni: Lazy<Int?> = lazyOf(5); println(ni); println(ni.value); println(ni.value == 5)
    val nq: Lazy<Sh?> = lazyOf(null as Sq?); println(nq); println(nq.value == null)
    val nl = lazyOf<List<Int>?>(null); println(nl.value == null); println(lazyOf<List<Int>?>(emptyList()).value == null)
    val long: Lazy<Long> = lazyOf(5); println(long.value + 1L)
    val s: Lazy<Sh> = lazyOf(Sq(1)); println(s); println(s.value is Sq); wide(s)
    val sq = lazyOf(Sq(2)); wide(sq); println(sq.value.n); wide(lazyOf(Sq(3)))
    val list: Lazy<List<Any>> = lazyOf(listOf(1, "a")); println(list); println(list.value.size)
    val shapes: Lazy<List<Sh>> = lazyOf(listOf(Sq(1))); println(shapes)
    val ml = lazyOf(mutableListOf(1)); ml.value.add(2); println(ml)
    println(gen("g")); println(gen<Any>(2).value); println(gen<Int?>(null)); println(gen(1.0))
    println(def()); println(def(lazyOf(1))); println(all(lazyOf(1), lazyOf(2), lazy { 3 }))
    println(either(true)); println(either(false)); println(either(false).value)
    println(inl('c')); println(inl<Any>(E.A))
    val f = lazyOf { x: Int -> x + 1 }; println(f.value(2))
    val fu = lazyOf { println("called") }; fu.value()
    println(lazyOf(E.B)); println(lazyOf(Id(3))); println(lazyOf(Id(3)).value.n); println(lazyOf(2.0)); println(lazyOf(1.5f)); println(lazyOf(3.toByte())); println(lazyOf(7u))
    println(lazyOf(Unit)); println(lazyOf(println("unit")).value)
    println(lazyOf(lazyOf(1))); println(lazyOf(lazy { 1 })); println(lazyOf(arrayOf(1)).value.size); println(lazyOf(1 to 2).value.first)
    val p = lazyOf(P(1)); println("made"); println(p); println("$p ${p.value.n}")
    var v = 1; val lv = lazyOf(v); v = 2; println("${lv.value} $v")
    var x: Lazy<Int> = lazy { 1 }; x = lazyOf(2); println(x); val nn: Lazy<Int>? = lazyOf(2); println(nn?.value); println(nn)
    println(lazyOf(1) == lazyOf(1)); println(l == l)
    val obj = lazyOf(object : Sh { val extra = 5 }); println(obj.value.extra)
    val obj2: Lazy<Sh> = lazyOf(object : Sh { override fun toString() = "obj" }); println(obj2)
    try { lazyOf(error("no")).value } catch (e: IllegalStateException) { println(e.message) }
    val t = try { lazyOf("1".toInt()) } catch (e: Exception) { lazyOf(0) }; println(t)
    println(listOf(1, 2).map { lazyOf(it) }); println(listOf(lazyOf(1), lazyOf(2)).map { it.value }); println(lazyOf(4).let { it.value })
}
