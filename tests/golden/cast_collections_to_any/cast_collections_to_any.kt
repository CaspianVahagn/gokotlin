class H(val xs: List<Int>?, val m: Map<String, List<Int>>)
fun take(a: Any?) { println(a == null) }
fun take2(a: Any) { println("taken") }
fun size(xs: List<Int>?) { if (xs is Any) println(xs.size) else println("null") }
fun w(xs: List<Int>?) {
    when (xs) {
        is Any -> println("any ${xs.size}")
        else -> println("none")
    }
    println(when (xs) { !is Any -> "n"; else -> "y" })
}
fun w2(s: Set<Int>?, a: Array<String>?) {
    println(when { s is Any && a is Any -> s.size + a.size; else -> -1 })
}
fun h(h: H) {
    println(h.xs is Any)
    take(h.xs as Any?)
    take(h.xs as? Any)
    println((h.m["a"] as Any?) == null)
    println(h.m["b"] is Any)
    val v = h.m["a"] as? Any
    println(v != null)
    try { take2(h.xs as Any) } catch (e: NullPointerException) { println("NPE") }
}
fun <T> g(x: List<T>?) { println(x is Any); take(x as Any?) }
fun make(): List<Int>? { println("make"); return null }
data class Q(val a: Int)
fun values(x: String, n: Int, b: Boolean, p: Q, c: Char) {
    println((x as Any?) != null)
    println((n as Any?) == null)
    println((b as Any?) != null)
    println((p as Any?) != null)
    println((c as? Any) != null)
    println((x as Any?))
    val a: Any? = x
    println(a != null)
}
fun maybe(x: String?, n: Int?) {
    println(x is Any)
    println((x as Any?) != null)
    println((n as Any?) != null)
    println((n as? Any) == null)
    println(n is Any)
}
fun kinds(se: MutableSet<Int>?, mp: Map<Int, String>?, ar: Array<Int>?, ia: IntArray?, co: Collection<Int>?, it: Iterable<Int>?, de: ArrayDeque<Int>?, sq: Sequence<Int>?) {
    println("${se is Any} ${mp is Any} ${ar is Any} ${ia is Any} ${co is Any} ${it is Any} ${de is Any} ${sq is Any}")
    println("${(se as? Any) != null} ${(mp as Any?) != null} ${(ar as Any?) == null} ${ia !is Any}")
    println("${co as? Any? == null} ${(it as Any?) != null} ${(de as? Any) == null} ${sq as Any? != null}")
    try { take2(mp as Any) } catch (e: NullPointerException) { println("NPE") }
}
fun main() {
    size(listOf(1)); size(null)
    w(listOf(1, 2)); w(null)
    w2(setOf(1), arrayOf("a")); w2(null, null)
    h(H(listOf(1), mapOf("a" to listOf(1)))); h(H(null, mapOf("b" to listOf())))
    g(listOf("x")); g<String>(null)
    println(make() is Any)
    println((make() as Any?) == null)
    println(listOf(1) is Any)
    values("s", 1, true, Q(1), 'c'); maybe("a", 1); maybe(null, null)
    kinds(mutableSetOf(1), mapOf(1 to "a"), arrayOf(1), intArrayOf(1), listOf(1), listOf(2), ArrayDeque<Int>(), sequenceOf(1))
    kinds(null, null, null, null, null, null, null, null)
}
