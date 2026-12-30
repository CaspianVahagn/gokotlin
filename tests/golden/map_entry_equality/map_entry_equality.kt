// P-828: `==` and `!=` of two map entries: equal keys and equal values, whatever their declared types; also nullable, generic, in a data class, an `Any`, a list and after inlining.
data class P(val n: Int)
data class Holder(val e: Map.Entry<Int, String>, val o: Map.Entry<Int, Int>?)
class Prop(val e: Map.Entry<String, Int>) { var last: Map.Entry<String, Int>? = null }
fun same(a: Map.Entry<Int, Int>, b: Map.Entry<Int, Int>) = a == b
fun sameN(a: Map.Entry<Int, Int>?, b: Map.Entry<Int, Int>?) = a == b
fun <K, V> sameG(a: Map.Entry<K, V>, b: Map.Entry<K, V>) = a == b
fun <K, V> sameGN(a: Map.Entry<K, V>?, b: Map.Entry<K, V>?) = a != b
fun <T> sameT(a: T, b: T) = a == b
inline fun <T> inl(a: T, b: T, f: (T, T) -> Boolean) = f(a, b)
inline fun <T> inlEq(a: T, b: T) = a == b
fun mk(n: Int): Map.Entry<Int, Int> { println("mk $n"); return mapOf(n to n).entries.first() }
fun two(): Map.Entry<Int, Int>? = mapOf(1 to 2).entries.firstOrNull()
fun basics() {
    val a = mapOf(1 to 2).entries.first(); val b = mapOf(1 to 2).entries.first(); val c = mapOf(1 to 3).entries.first()
    println("1 ${a == b} ${a != b} ${a == c} ${a != c} ${!(a == b)}")
    println("2 ${same(a, b)} ${same(a, c)} ${sameN(a, b)} ${sameN(a, null)} ${sameN(null, null)} ${sameN(null, a)} ${sameN(a, c)}")
    println("3 ${sameG(a, b)} ${sameG(a, c)} ${sameGN(a, b)} ${sameGN(a, null)} ${sameGN<Int, Int>(null, null)} ${sameT(a, b)} ${sameT(a, c)} ${sameT<Map.Entry<Int, Int>?>(a, null)}")
    println("4 ${inl(a, b) { x, y -> x == y }} ${inlEq(a, b)} ${inlEq(a, c)} ${inlEq<Map.Entry<Int, Int>?>(a, null)}")
    println("5 ${mk(1) == mk(1)} ${mk(2) != mk(3)}")
    val n: Map.Entry<Int, Int>? = two()
    println("6 ${n == a} ${a == n} ${n != a} ${n == two()} ${n == null} ${n != null}")
    val any: Any = a; val anyN: Any? = null
    println("7 ${any == b} ${b == any} ${any == c} ${anyN == b} ${b == anyN} ${any == n} ${n == any}")
    val e1 = mapOf("a" to P(1)).entries.first(); val e2 = mapOf("a" to P(1)).entries.first(); val e3 = mapOf("a" to P(2)).entries.first()
    println("8 ${e1 == e2} ${e1 == e3}")
    val l1 = mapOf(1 to listOf(1, 2)).entries.first(); val l2 = mapOf(1 to listOf(1, 2)).entries.first()
    println("9 ${l1 == l2}")
    val ln = mapOf<Int, List<Int>?>(1 to null).entries.first(); val le = mapOf<Int, List<Int>?>(1 to emptyList()).entries.first()
    println("10 ${ln == le} ${ln == ln} ${le == le} ${ln != le}")
    val d1 = mapOf(1.0 to Double.NaN).entries.first(); val d2 = mapOf(1.0 to Double.NaN).entries.first()
    val z1 = mapOf(1 to 0.0).entries.first(); val z2 = mapOf(1 to -0.0).entries.first()
    println("11 ${d1 == d2} ${z1 == z2}")
    val wide: Map.Entry<Int, Any> = mapOf<Int, Any>(1 to 2).entries.first()
    println("13 ${wide == a} ${a == wide} ${wide == c}")
    println("14 ${mapOf(1 to 2, 3 to 4).filter { it == a }} ${mapOf(1 to 2).any { e -> e == b }} ${mapOf(1 to 2).count { it != b }} ${mapOf(1 to 2).entries.all { it == a }}")
    for (e in mapOf(1 to 2)) println("15 ${e == a} ${a == e} ${e != c}")
    println("16 ${Holder(l(1), null) == Holder(l(1), null)} ${Holder(l(1), a) == Holder(l(1), b)} ${Holder(l(1), a) == Holder(l(1), c)}")
    println("17 ${listOf(a, c).contains(b)} ${listOf(a, c).indexOf(b)} ${listOf(a) == listOf(b)} ${(a to 1) == (b to 1)}")
    val p = Prop(mapOf("k" to 1).entries.first()); p.last = p.e
    println("18 ${p.last == p.e} ${p.e == p.last} ${p.last?.let { it == p.e }}")
    println("19 " + when { a == b -> "eq"; else -> "ne" } + if (a != c) "ne" else "eq")
    println("20 " + when (a) { c -> "c"; b -> "b"; else -> "-" })
    val m = mutableMapOf(1 to 2); val me = m.entries.first()
    println("21 ${me == a} ${a == me} ${me == me}")
    val f: (Map.Entry<Int, Int>, Map.Entry<Int, Int>) -> Boolean = { x, y -> x == y }
    println("22 ${f(a, b)} ${a.equals(b)} ${a.equals(c)} ${n?.equals(b)}")
    val lk = linkedMapOf(1 to 2).entries.first(); println("23 ${lk == a} ${a == lk}")
    println("26 ${mapOf(1 to 2).maxByOrNull { it.value } == a} ${mapOf(1 to 2).entries.firstOrNull { it.key == 9 } == a}")
    println("27 ${mapOf(1 to 2).entries.first() == mapOf(1 to 2).entries.first()} ${mapOf(1 to 2).entries == mapOf(1 to 2).entries}")
}
fun l(n: Int) = mapOf(n to "x").entries.first()
interface Shape
data class Square(val n: Int) : Shape
class Id(val n: Int) { override fun equals(other: Any?) = other is Id && other.n == n || other == null; override fun hashCode() = n }
enum class C { A, B }
@JvmInline value class V(val n: Int)
class B<K, V>(val e: Map.Entry<K, V>) { fun eq(o: B<K, V>) = e == o.e; fun eqN(o: Map.Entry<K, V>?) = e == o }
inline fun <reified K, V> isE(a: Map.Entry<K, V>, b: Any?) = a == b
fun <E : Map.Entry<Int, Int>> bnd(a: E, b: E) = a == b
fun types() {
    val a: Map.Entry<Int, Shape> = mapOf<Int, Shape>(1 to Square(2)).entries.first()
    val b: Map.Entry<Int, Square> = mapOf(1 to Square(2)).entries.first()
    println("t1 ${a == b} ${b == a} ${b != a}")
    val i = mapOf(1 to Id(1)).entries.first(); val n = mapOf<Int, Id?>(1 to null).entries.first()
    println("t2 ${i == n}"); println("t2b ${n == i}")
    val e = mapOf(C.A to C.B).entries.first(); println("t3 ${e == mapOf(C.A to C.B).entries.first()} ${e == mapOf(C.A to C.A).entries.first()}")
    val v = mapOf(1 to V(2)).entries.first(); println("t4 ${v == mapOf(1 to V(2)).entries.first()} ${v == mapOf(1 to V(3)).entries.first()}")
    println("t5 ${B(e).eq(B(e))} ${B(v).eqN(null)} ${B(v).eqN(v)}")
    println("t6 ${isE(e, e)} ${isE(e, null)} ${isE(e, 5)} ${bnd(mapOf(1 to 1).entries.first(), mapOf(1 to 1).entries.first())}")
    val fn = { 1 }; println("t8 ${mapOf(1 to fn).entries.first() == mapOf(1 to fn).entries.first()}")
    val mm = mapOf(1 to mapOf(1 to 2)).entries.first(); println("t10 ${mm == mapOf(1 to mapOf(1 to 2)).entries.first()}")
    val lng = mapOf(1 to 2L).entries.first(); val any: Map.Entry<Int, Any> = mapOf<Int, Any>(1 to 2L).entries.first(); println("t11 ${lng == any}")
    val pr = mapOf(1 to (1 to "a")).entries.first(); println("t12 ${pr == mapOf(1 to (1 to "a")).entries.first()}")
    val sorted = mapOf(2 to 1, 1 to 1).entries.sortedBy { it.key }; println("t13 ${sorted[0] == sorted[1]} ${sorted[0] == sorted[0]} ${sorted.first() == sorted.firstOrNull()}")
    var x = sorted[0]; val g = { x == sorted[1] }; println("t14 ${g()}"); x = sorted[1]; println("t15 ${g()}")
    println("t16 ${sorted.zipWithNext { p, q -> p == q }} ${sorted.map { it == x }}")
}

// The way out for an entry with an array, which `==` refuses (map_entry_equality_unsupported).
fun arrays() {
    val a = mapOf(1 to intArrayOf(1)).entries.first(); val b = mapOf(1 to intArrayOf(1)).entries.first()
    println("w ${a.key == b.key && a.value.contentEquals(b.value)} ${a.key == b.key && a.value === b.value} ${a.key == a.key && a.value === a.value}")
}

fun main() {
    basics()
    types()
    arrays()
}
