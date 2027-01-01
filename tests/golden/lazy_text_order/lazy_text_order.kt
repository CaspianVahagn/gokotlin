// P-874: the text of a `Lazy` beside reads that compute it, and values whose `toString` has an effect or throws
val log = mutableListOf<String>()
class T(val n: Int) { override fun toString(): String { log.add("t$n"); return "T$n" } }
class Bad { override fun toString(): String = throw IllegalStateException("bad text") }
class Own(val l: Lazy<Int>) { override fun toString() = "Own($l)" }
fun force(l: Lazy<Int>): Int = l.value
fun main() {
    val l = lazy { 5 }
    println("$l ${l.value} $l")
    val k = lazy { 6 }
    println("$k ${force(k)} $k")
    val q = lazy { 7 }
    println("$q ${if (q.value > 3) { val n = q.value; n + 1 } else 0} $q")
    val a = lazy { 8 }
    println("" + a + a.isInitialized() + a.value + a.isInitialized() + a)
    val t = lazy { T(1) }
    t.value
    println("$log $t ${log.size} $log")
    println("${log.size} $t ${if (log.size > 2) { val n = log.size; n } else -1}")
    val b = lazy { Bad() }
    println(b); b.value
    try { println(b) } catch (e: IllegalStateException) { println(e.message) }
    try { println("$b") } catch (e: IllegalStateException) { println(e.message) }
    val o = lazy { 1 }; val w = Own(o)
    println("$w ${o.value} $w")
    val n: Lazy<Int>? = if (log.size > 100) null else lazy { 9 }
    println("$n ${n?.value} $n ${n!!.isInitialized()}")
    val isI = lazy { 3 }
    println(listOf(isI.isInitialized(), isI.value == 3, isI.isInitialized()))
    val any: Any? = n
    println(any)
    val ns: List<Lazy<Int>?> = listOf(null, l); println(ns); println(ns.map { it?.value })
    val f = lazy { { 3 } }; println(f); println(f.value())
    val arr = arrayOf(l, k); println(arr.toList()); println(arr[0].isInitialized())
    println(listOf(l, k).sumOf { it.value }); val (x, y) = Pair(l, k); println("$x $y")
    val e = lazy { emptyList<Int>() }; e.value; println(e); val ne = lazy<List<Int>?> { null }; ne.value; println(ne)
}
