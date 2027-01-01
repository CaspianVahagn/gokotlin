// P-874: `Lazy<Int>?` in properties, parameters, results, lists and type parameters
interface Sh { fun n(): Int }
class Sq(val n: Int) : Sh { override fun n() = n; override fun toString() = "Sq$n" }
class H(val l: Lazy<Int>? = null, var m: Lazy<Sh>? = null)
fun pick(b: Boolean): Lazy<Int>? = if (b) lazy { 1 } else null
fun wide(l: Lazy<Sh>?) = println("${l == null} $l ${l?.isInitialized()} ${l?.value?.n()} $l ${l?.isInitialized()}")
fun anyOf(l: Lazy<Any>) = println("$l ${l.value} $l")
fun <T> id(t: T): T = t
fun <T : Any> nn(t: T?): Boolean = t == null
var topl: Lazy<String>? = null
fun main() {
    println(H().l); println(H().l == null); val h = H(lazy { 3 }); println(h.l!!.value); println(h.l)
    h.m = lazy { Sq(2) }; println(h.m); println(h.m?.value); println(h.m); h.m = null; println(h.m)
    println(pick(true)?.value ?: -1); println(pick(false)?.value ?: -1); println(pick(false) ?: "none")
    wide(null); wide(lazy { Sq(3) }); val s: Lazy<Sq>? = lazy { Sq(4) }; wide(s); println(s); val s0: Lazy<Sq>? = null; wide(s0)
    anyOf(lazy { 2.0 }); val i = lazy { 3 }; anyOf(i); println(i.isInitialized())
    println(id(pick(false))); println(nn(pick(false))); println(nn(pick(true))); println(id<Any?>(pick(false)) == null)
    topl = lazy { "top" }; println(topl?.value); println("$topl"); topl = null; println(topl)
    val m = mapOf("a" to pick(true), "b" to null); println(m["b"]); println(m["a"]?.value); println(m)
    var v: Lazy<Int>? = null; for (k in 0..1) { if (v != null) println(v.value); v = lazy { k } }; println(v?.value)
    val r = runCatching { pick(false)!!.value }; println(r.isFailure)
    pick(true)?.let { println(it.isInitialized()) }; println((pick(true) as Lazy<Int>).value)
    val a = lazy { 1 }; val b: Lazy<Int>? = a; println(a == b); println(a === b); println(b!!.equals(a)); println(b == null)
    val fs = lazy<Int?> { null }; println(fs.value); println("$fs"); val dd: Lazy<Lazy<Int>?> = lazy { null }; println(dd); dd.value; println(dd)
}
