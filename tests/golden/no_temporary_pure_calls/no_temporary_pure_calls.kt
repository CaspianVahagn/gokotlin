@JvmInline value class V1(val x: Double)
class V(val x: Double, val y: Double) { infix fun dot(o: V): Double = x * o.x + y * o.y }
class P { var a: Double = 0.0; var b: Double = 0.0 }
fun gap(p: P, m: V, n: V): Double = p.a + (m dot n) + p.b * (n dot n)
class Pointer { var move: (V1) -> Unit = {} }
fun fire(p: Pointer) { p.move(V1(3.0)) }
private inline fun handled(b: Boolean, f: () -> Unit): Boolean { if (b) { f(); return true }; return false }
fun useHandled(b: Boolean) = handled(b) { println("x") }
fun drop(xs: MutableList<Int>) { xs.retainAll { x -> val keep = x > 1; keep } }
fun drop2(xs: MutableList<Int>) { xs.removeAll { x -> val keep = x > 1; keep } }
fun later(f: () -> Unit): Int { f(); return 1 }
val top = later { val red = "red"; println(red) }
val fib = sequence { var a = 0; var b = 1; while (true) { yield(a); val c = a + b; a = b; b = c } }
data class K(val id: Int, val s: String)
fun sortSet(set: Set<K>) = set.sortedByDescending { it.id }
fun firstOf(set: Set<K>) = set.first()
fun entry(m: Map<String, K>) = m.entries.first()
fun single(m: Map<String, K>) = m.values.single()
fun sizes(xs: List<K>) = xs.groupBy { it.id }.mapValues { it.value.size }
fun codes(a: String, b: String) = a.last().code - b.last().code
fun keys(m: Map<K, Int>) { for ((k, v) in m) println(k.s + v) }
fun main() {
    val p = P(); p.a = 1.0; p.b = 2.0
    println(gap(p, V(1.0, 2.0), V(3.0, 4.0)))
    val q = Pointer(); q.move = { println(it.x) }; fire(q)
    println(useHandled(true))
    val l = mutableListOf(1, 2, 3); drop(l); println(l); drop2(l); println(l)
    println(top); println(fib.take(5).toList())
    val s = setOf(K(1, "a"), K(2, "b"))
    println(sortSet(s)); println(firstOf(setOf(K(1, "a")))); println(entry(mapOf("a" to K(1, "z")))); println(single(mapOf("a" to K(1, "z"))))
    println(sizes(listOf(K(1, "a"), K(1, "b")))); println(codes("ab", "ac")); keys(mapOf(K(1, "a") to 2))
}
