// P-481 (Q1186, Q1162): two collections are equal when their elements are, whatever element types they are declared with (`List<Int>`, `List<Int?>`, `List<Any>`), and an
// `Int` is no `Long`. Every pair of the list types: `==`, `equals`, as values of `Any`, in a list, in a map, `contains`, `indexOf`, and the hash codes.
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

data class Row(val xs: List<Any?>, val m: Map<String, Any?>)

data class Box<T>(val x: T, val ys: List<T>)

data class Two<K, V>(val k: K, val v: Map<K, V>)

fun any(a: Any?, b: Any?) = a == b

fun <A, B> gen(a: A, b: B) = a == b

fun line(name: String, vararg r: Boolean) = println(name + " " + r.joinToString("") { if (it) "1" else "0" })

fun table(li: List<Int>, ln: List<Int?>, la: List<Any>, lq: List<Any?>, lm: List<Number>, ll: List<Long>, ls: List<String?>) {
    line("li li", li == li, li.equals(li), any(li, li), gen(li, li), listOf<Any>(li) == listOf<Any?>(li), mapOf("k" to li as Any) == mapOf<String, Any?>("k" to li), listOf<Any?>(li).contains(li), Pair(li, 1).equals(Pair(li, 1)), (li as Any).hashCode() == li.hashCode())
    line("li ln", li == ln, li.equals(ln), any(li, ln), gen(li, ln), listOf<Any>(li) == listOf<Any?>(ln), mapOf("k" to li as Any) == mapOf<String, Any?>("k" to ln), listOf<Any?>(li).contains(ln), Pair(li, 1).equals(Pair(ln, 1)), (li as Any).hashCode() == ln.hashCode())
    line("li la", li == la, li.equals(la), any(li, la), gen(li, la), listOf<Any>(li) == listOf<Any?>(la), mapOf("k" to li as Any) == mapOf<String, Any?>("k" to la), listOf<Any?>(li).contains(la), Pair(li, 1).equals(Pair(la, 1)), (li as Any).hashCode() == la.hashCode())
    line("li lq", li == lq, li.equals(lq), any(li, lq), gen(li, lq), listOf<Any>(li) == listOf<Any?>(lq), mapOf("k" to li as Any) == mapOf<String, Any?>("k" to lq), listOf<Any?>(li).contains(lq), Pair(li, 1).equals(Pair(lq, 1)), (li as Any).hashCode() == lq.hashCode())
    line("li lm", li == lm, li.equals(lm), any(li, lm), gen(li, lm), listOf<Any>(li) == listOf<Any?>(lm), mapOf("k" to li as Any) == mapOf<String, Any?>("k" to lm), listOf<Any?>(li).contains(lm), Pair(li, 1).equals(Pair(lm, 1)), (li as Any).hashCode() == lm.hashCode())
    line("li ll", li.equals(ll), any(li, ll), gen(li, ll), listOf<Any>(li) == listOf<Any?>(ll), mapOf("k" to li as Any) == mapOf<String, Any?>("k" to ll), listOf<Any?>(li).contains(ll), Pair(li, 1).equals(Pair(ll, 1)), (li as Any).hashCode() == ll.hashCode())
    line("li ls", li.equals(ls), any(li, ls), gen(li, ls), listOf<Any>(li) == listOf<Any?>(ls), mapOf("k" to li as Any) == mapOf<String, Any?>("k" to ls), listOf<Any?>(li).contains(ls), Pair(li, 1).equals(Pair(ls, 1)), (li as Any).hashCode() == ls.hashCode())
    line("ln li", ln == li, ln.equals(li), any(ln, li), gen(ln, li), listOf<Any>(ln) == listOf<Any?>(li), mapOf("k" to ln as Any) == mapOf<String, Any?>("k" to li), listOf<Any?>(ln).contains(li), Pair(ln, 1).equals(Pair(li, 1)), (ln as Any).hashCode() == li.hashCode())
    line("ln ln", ln == ln, ln.equals(ln), any(ln, ln), gen(ln, ln), listOf<Any>(ln) == listOf<Any?>(ln), mapOf("k" to ln as Any) == mapOf<String, Any?>("k" to ln), listOf<Any?>(ln).contains(ln), Pair(ln, 1).equals(Pair(ln, 1)), (ln as Any).hashCode() == ln.hashCode())
    line("ln la", ln == la, ln.equals(la), any(ln, la), gen(ln, la), listOf<Any>(ln) == listOf<Any?>(la), mapOf("k" to ln as Any) == mapOf<String, Any?>("k" to la), listOf<Any?>(ln).contains(la), Pair(ln, 1).equals(Pair(la, 1)), (ln as Any).hashCode() == la.hashCode())
    line("ln lq", ln == lq, ln.equals(lq), any(ln, lq), gen(ln, lq), listOf<Any>(ln) == listOf<Any?>(lq), mapOf("k" to ln as Any) == mapOf<String, Any?>("k" to lq), listOf<Any?>(ln).contains(lq), Pair(ln, 1).equals(Pair(lq, 1)), (ln as Any).hashCode() == lq.hashCode())
    line("ln lm", ln == lm, ln.equals(lm), any(ln, lm), gen(ln, lm), listOf<Any>(ln) == listOf<Any?>(lm), mapOf("k" to ln as Any) == mapOf<String, Any?>("k" to lm), listOf<Any?>(ln).contains(lm), Pair(ln, 1).equals(Pair(lm, 1)), (ln as Any).hashCode() == lm.hashCode())
    line("ln ll", ln.equals(ll), any(ln, ll), gen(ln, ll), listOf<Any>(ln) == listOf<Any?>(ll), mapOf("k" to ln as Any) == mapOf<String, Any?>("k" to ll), listOf<Any?>(ln).contains(ll), Pair(ln, 1).equals(Pair(ll, 1)), (ln as Any).hashCode() == ll.hashCode())
    line("ln ls", ln.equals(ls), any(ln, ls), gen(ln, ls), listOf<Any>(ln) == listOf<Any?>(ls), mapOf("k" to ln as Any) == mapOf<String, Any?>("k" to ls), listOf<Any?>(ln).contains(ls), Pair(ln, 1).equals(Pair(ls, 1)), (ln as Any).hashCode() == ls.hashCode())
    line("la li", la == li, la.equals(li), any(la, li), gen(la, li), listOf<Any>(la) == listOf<Any?>(li), mapOf("k" to la as Any) == mapOf<String, Any?>("k" to li), listOf<Any?>(la).contains(li), Pair(la, 1).equals(Pair(li, 1)), (la as Any).hashCode() == li.hashCode())
    line("la ln", la == ln, la.equals(ln), any(la, ln), gen(la, ln), listOf<Any>(la) == listOf<Any?>(ln), mapOf("k" to la as Any) == mapOf<String, Any?>("k" to ln), listOf<Any?>(la).contains(ln), Pair(la, 1).equals(Pair(ln, 1)), (la as Any).hashCode() == ln.hashCode())
    line("la la", la == la, la.equals(la), any(la, la), gen(la, la), listOf<Any>(la) == listOf<Any?>(la), mapOf("k" to la as Any) == mapOf<String, Any?>("k" to la), listOf<Any?>(la).contains(la), Pair(la, 1).equals(Pair(la, 1)), (la as Any).hashCode() == la.hashCode())
    line("la lq", la == lq, la.equals(lq), any(la, lq), gen(la, lq), listOf<Any>(la) == listOf<Any?>(lq), mapOf("k" to la as Any) == mapOf<String, Any?>("k" to lq), listOf<Any?>(la).contains(lq), Pair(la, 1).equals(Pair(lq, 1)), (la as Any).hashCode() == lq.hashCode())
    line("la lm", la == lm, la.equals(lm), any(la, lm), gen(la, lm), listOf<Any>(la) == listOf<Any?>(lm), mapOf("k" to la as Any) == mapOf<String, Any?>("k" to lm), listOf<Any?>(la).contains(lm), Pair(la, 1).equals(Pair(lm, 1)), (la as Any).hashCode() == lm.hashCode())
    line("la ll", la == ll, la.equals(ll), any(la, ll), gen(la, ll), listOf<Any>(la) == listOf<Any?>(ll), mapOf("k" to la as Any) == mapOf<String, Any?>("k" to ll), listOf<Any?>(la).contains(ll), Pair(la, 1).equals(Pair(ll, 1)), (la as Any).hashCode() == ll.hashCode())
    line("la ls", la == ls, la.equals(ls), any(la, ls), gen(la, ls), listOf<Any>(la) == listOf<Any?>(ls), mapOf("k" to la as Any) == mapOf<String, Any?>("k" to ls), listOf<Any?>(la).contains(ls), Pair(la, 1).equals(Pair(ls, 1)), (la as Any).hashCode() == ls.hashCode())
    line("lq li", lq == li, lq.equals(li), any(lq, li), gen(lq, li), listOf<Any>(lq) == listOf<Any?>(li), mapOf("k" to lq as Any) == mapOf<String, Any?>("k" to li), listOf<Any?>(lq).contains(li), Pair(lq, 1).equals(Pair(li, 1)), (lq as Any).hashCode() == li.hashCode())
    line("lq ln", lq == ln, lq.equals(ln), any(lq, ln), gen(lq, ln), listOf<Any>(lq) == listOf<Any?>(ln), mapOf("k" to lq as Any) == mapOf<String, Any?>("k" to ln), listOf<Any?>(lq).contains(ln), Pair(lq, 1).equals(Pair(ln, 1)), (lq as Any).hashCode() == ln.hashCode())
    line("lq la", lq == la, lq.equals(la), any(lq, la), gen(lq, la), listOf<Any>(lq) == listOf<Any?>(la), mapOf("k" to lq as Any) == mapOf<String, Any?>("k" to la), listOf<Any?>(lq).contains(la), Pair(lq, 1).equals(Pair(la, 1)), (lq as Any).hashCode() == la.hashCode())
    line("lq lq", lq == lq, lq.equals(lq), any(lq, lq), gen(lq, lq), listOf<Any>(lq) == listOf<Any?>(lq), mapOf("k" to lq as Any) == mapOf<String, Any?>("k" to lq), listOf<Any?>(lq).contains(lq), Pair(lq, 1).equals(Pair(lq, 1)), (lq as Any).hashCode() == lq.hashCode())
    line("lq lm", lq == lm, lq.equals(lm), any(lq, lm), gen(lq, lm), listOf<Any>(lq) == listOf<Any?>(lm), mapOf("k" to lq as Any) == mapOf<String, Any?>("k" to lm), listOf<Any?>(lq).contains(lm), Pair(lq, 1).equals(Pair(lm, 1)), (lq as Any).hashCode() == lm.hashCode())
    line("lq ll", lq == ll, lq.equals(ll), any(lq, ll), gen(lq, ll), listOf<Any>(lq) == listOf<Any?>(ll), mapOf("k" to lq as Any) == mapOf<String, Any?>("k" to ll), listOf<Any?>(lq).contains(ll), Pair(lq, 1).equals(Pair(ll, 1)), (lq as Any).hashCode() == ll.hashCode())
    line("lq ls", lq == ls, lq.equals(ls), any(lq, ls), gen(lq, ls), listOf<Any>(lq) == listOf<Any?>(ls), mapOf("k" to lq as Any) == mapOf<String, Any?>("k" to ls), listOf<Any?>(lq).contains(ls), Pair(lq, 1).equals(Pair(ls, 1)), (lq as Any).hashCode() == ls.hashCode())
    line("lm li", lm == li, lm.equals(li), any(lm, li), gen(lm, li), listOf<Any>(lm) == listOf<Any?>(li), mapOf("k" to lm as Any) == mapOf<String, Any?>("k" to li), listOf<Any?>(lm).contains(li), Pair(lm, 1).equals(Pair(li, 1)), (lm as Any).hashCode() == li.hashCode())
    line("lm ln", lm == ln, lm.equals(ln), any(lm, ln), gen(lm, ln), listOf<Any>(lm) == listOf<Any?>(ln), mapOf("k" to lm as Any) == mapOf<String, Any?>("k" to ln), listOf<Any?>(lm).contains(ln), Pair(lm, 1).equals(Pair(ln, 1)), (lm as Any).hashCode() == ln.hashCode())
    line("lm la", lm == la, lm.equals(la), any(lm, la), gen(lm, la), listOf<Any>(lm) == listOf<Any?>(la), mapOf("k" to lm as Any) == mapOf<String, Any?>("k" to la), listOf<Any?>(lm).contains(la), Pair(lm, 1).equals(Pair(la, 1)), (lm as Any).hashCode() == la.hashCode())
    line("lm lq", lm == lq, lm.equals(lq), any(lm, lq), gen(lm, lq), listOf<Any>(lm) == listOf<Any?>(lq), mapOf("k" to lm as Any) == mapOf<String, Any?>("k" to lq), listOf<Any?>(lm).contains(lq), Pair(lm, 1).equals(Pair(lq, 1)), (lm as Any).hashCode() == lq.hashCode())
    line("lm lm", lm == lm, lm.equals(lm), any(lm, lm), gen(lm, lm), listOf<Any>(lm) == listOf<Any?>(lm), mapOf("k" to lm as Any) == mapOf<String, Any?>("k" to lm), listOf<Any?>(lm).contains(lm), Pair(lm, 1).equals(Pair(lm, 1)), (lm as Any).hashCode() == lm.hashCode())
    line("lm ll", lm == ll, lm.equals(ll), any(lm, ll), gen(lm, ll), listOf<Any>(lm) == listOf<Any?>(ll), mapOf("k" to lm as Any) == mapOf<String, Any?>("k" to ll), listOf<Any?>(lm).contains(ll), Pair(lm, 1).equals(Pair(ll, 1)), (lm as Any).hashCode() == ll.hashCode())
    line("lm ls", lm.equals(ls), any(lm, ls), gen(lm, ls), listOf<Any>(lm) == listOf<Any?>(ls), mapOf("k" to lm as Any) == mapOf<String, Any?>("k" to ls), listOf<Any?>(lm).contains(ls), Pair(lm, 1).equals(Pair(ls, 1)), (lm as Any).hashCode() == ls.hashCode())
    line("ll li", ll.equals(li), any(ll, li), gen(ll, li), listOf<Any>(ll) == listOf<Any?>(li), mapOf("k" to ll as Any) == mapOf<String, Any?>("k" to li), listOf<Any?>(ll).contains(li), Pair(ll, 1).equals(Pair(li, 1)), (ll as Any).hashCode() == li.hashCode())
    line("ll ln", ll.equals(ln), any(ll, ln), gen(ll, ln), listOf<Any>(ll) == listOf<Any?>(ln), mapOf("k" to ll as Any) == mapOf<String, Any?>("k" to ln), listOf<Any?>(ll).contains(ln), Pair(ll, 1).equals(Pair(ln, 1)), (ll as Any).hashCode() == ln.hashCode())
    line("ll la", ll == la, ll.equals(la), any(ll, la), gen(ll, la), listOf<Any>(ll) == listOf<Any?>(la), mapOf("k" to ll as Any) == mapOf<String, Any?>("k" to la), listOf<Any?>(ll).contains(la), Pair(ll, 1).equals(Pair(la, 1)), (ll as Any).hashCode() == la.hashCode())
    line("ll lq", ll == lq, ll.equals(lq), any(ll, lq), gen(ll, lq), listOf<Any>(ll) == listOf<Any?>(lq), mapOf("k" to ll as Any) == mapOf<String, Any?>("k" to lq), listOf<Any?>(ll).contains(lq), Pair(ll, 1).equals(Pair(lq, 1)), (ll as Any).hashCode() == lq.hashCode())
    line("ll lm", ll == lm, ll.equals(lm), any(ll, lm), gen(ll, lm), listOf<Any>(ll) == listOf<Any?>(lm), mapOf("k" to ll as Any) == mapOf<String, Any?>("k" to lm), listOf<Any?>(ll).contains(lm), Pair(ll, 1).equals(Pair(lm, 1)), (ll as Any).hashCode() == lm.hashCode())
    line("ll ll", ll == ll, ll.equals(ll), any(ll, ll), gen(ll, ll), listOf<Any>(ll) == listOf<Any?>(ll), mapOf("k" to ll as Any) == mapOf<String, Any?>("k" to ll), listOf<Any?>(ll).contains(ll), Pair(ll, 1).equals(Pair(ll, 1)), (ll as Any).hashCode() == ll.hashCode())
    line("ll ls", ll.equals(ls), any(ll, ls), gen(ll, ls), listOf<Any>(ll) == listOf<Any?>(ls), mapOf("k" to ll as Any) == mapOf<String, Any?>("k" to ls), listOf<Any?>(ll).contains(ls), Pair(ll, 1).equals(Pair(ls, 1)), (ll as Any).hashCode() == ls.hashCode())
    line("ls li", ls.equals(li), any(ls, li), gen(ls, li), listOf<Any>(ls) == listOf<Any?>(li), mapOf("k" to ls as Any) == mapOf<String, Any?>("k" to li), listOf<Any?>(ls).contains(li), Pair(ls, 1).equals(Pair(li, 1)), (ls as Any).hashCode() == li.hashCode())
    line("ls ln", ls.equals(ln), any(ls, ln), gen(ls, ln), listOf<Any>(ls) == listOf<Any?>(ln), mapOf("k" to ls as Any) == mapOf<String, Any?>("k" to ln), listOf<Any?>(ls).contains(ln), Pair(ls, 1).equals(Pair(ln, 1)), (ls as Any).hashCode() == ln.hashCode())
    line("ls la", ls == la, ls.equals(la), any(ls, la), gen(ls, la), listOf<Any>(ls) == listOf<Any?>(la), mapOf("k" to ls as Any) == mapOf<String, Any?>("k" to la), listOf<Any?>(ls).contains(la), Pair(ls, 1).equals(Pair(la, 1)), (ls as Any).hashCode() == la.hashCode())
    line("ls lq", ls == lq, ls.equals(lq), any(ls, lq), gen(ls, lq), listOf<Any>(ls) == listOf<Any?>(lq), mapOf("k" to ls as Any) == mapOf<String, Any?>("k" to lq), listOf<Any?>(ls).contains(lq), Pair(ls, 1).equals(Pair(lq, 1)), (ls as Any).hashCode() == lq.hashCode())
    line("ls lm", ls.equals(lm), any(ls, lm), gen(ls, lm), listOf<Any>(ls) == listOf<Any?>(lm), mapOf("k" to ls as Any) == mapOf<String, Any?>("k" to lm), listOf<Any?>(ls).contains(lm), Pair(ls, 1).equals(Pair(lm, 1)), (ls as Any).hashCode() == lm.hashCode())
    line("ls ll", ls.equals(ll), any(ls, ll), gen(ls, ll), listOf<Any>(ls) == listOf<Any?>(ll), mapOf("k" to ls as Any) == mapOf<String, Any?>("k" to ll), listOf<Any?>(ls).contains(ll), Pair(ls, 1).equals(Pair(ll, 1)), (ls as Any).hashCode() == ll.hashCode())
    line("ls ls", ls == ls, ls.equals(ls), any(ls, ls), gen(ls, ls), listOf<Any>(ls) == listOf<Any?>(ls), mapOf("k" to ls as Any) == mapOf<String, Any?>("k" to ls), listOf<Any?>(ls).contains(ls), Pair(ls, 1).equals(Pair(ls, 1)), (ls as Any).hashCode() == ls.hashCode())
}

fun nested(li: List<Int>, ln: List<Int?>) {
    val a: List<List<Int>> = listOf(li, listOf())
    val b: List<List<Int?>> = listOf(ln, listOf())
    val c: List<Any> = listOf(li, listOf<Int>())
    val d: List<List<Int>?> = listOf(li, null)
    println("${a == b} ${a == c} ${b == c} ${a == d} ${d.equals(c)} ${any(a, b)} ${any(a, d)} ${any(c, d)} ${a.hashCode() == c.hashCode()} ${d.hashCode()}")
}

fun maps() {
    val a: Map<String, Int> = mapOf("a" to 1, "b" to 2)
    val b: Map<String, Int?> = mapOf("b" to 2, "a" to 1)
    val c: Map<String, Any?> = mapOf("a" to 1, "b" to 2)
    val d: Map<String, Any?> = mapOf("a" to 1L, "b" to 2)
    val n: Map<String, Int?> = mapOf("a" to 1, "c" to null)
    println("${a == b} ${a == c} ${b == c} ${c == d} ${any(a, b)} ${gen(c, a)} ${a == n} ${any(n, mapOf("a" to 1, "d" to null))} ${a.hashCode() == c.hashCode()}")
    println("${any(mapOf(1 to 1), mapOf(1L to 1))} ${any(emptyMap<Int, Int>(), emptyMap<String, Any>())} ${any(setOf(1, 2), setOf(2, 1))} ${any(setOf(1), listOf(1))} ${any(emptySet<Int>(), emptyMap<Int, Int>())}")
    println("${mapOf(1 to listOf(1), 2 to listOf(2)).entries == mapOf(2 to listOf<Any>(2), 1 to listOf<Any>(1)).entries} ${mapOf(1 to listOf(1)).entries} ${mapOf(1 to listOf(1)).entries.hashCode()}")
}

fun bytes() {
    val u: List<UByte> = listOf(200u)
    val s: List<Byte> = listOf(-56)
    println("$u $s ${any(u, s)} ${any(s, u)} ${gen(u, s)} ${any(u, listOf<UByte>(200u))} ${any(s, listOf<Byte>(-56))} ${listOf(u)} ${Pair(u, s)}")
    println("${u.hashCode()} ${any(u.hashCode(), s.hashCode())} ${200.toUByte().hashCode()} ${60000.toUShort().hashCode()} ${any(emptyList<UByte>(), emptyList<Byte>())}")
}

fun main() {
    table(listOf(1, 2), listOf(1, 2), listOf(1, 2), listOf(1, 2), listOf(1, 2), listOf(1L, 2L), listOf("1", "2"))
    nested(listOf(1, 2), listOf(1, 2))
    maps()
    bytes()
    val li: List<Int> = listOf(1, 2)
    val ln: List<Int?> = listOf(1, 2)
    val la: List<Any> = listOf(1, 2)
    println("${Row(li, mapOf("k" to li)) == Row(la, mapOf("k" to ln))} ${Row(li, mapOf()).hashCode() == Row(la, mapOf()).hashCode()}")
    // `Box<Int>` and `Box<Int?>` are one class
    val b1: Any = Box(1, li)
    val b2: Any = Box<Int?>(1, ln)
    println("${b1 == b2} ${b1.hashCode() == b2.hashCode()} ${b1 == Box<Any>(1L, la)} ${any(Two("k", mapOf("k" to 1)), Two<String, Any?>("k", mapOf<String, Any?>("k" to 1)))} ${Box(b1, listOf()) == Box(b2, listOf())}")
    val m: MutableList<List<Any?>> = mutableListOf(li, la, listOf<Any?>(null))
    println("${m.indexOf(ln)} ${m.lastIndexOf(la)} ${m.remove(la)} $m ${m.count { it == la }}")
    assertEquals<Any?>(li, ln)
    assertEquals<List<Any?>>(li, la)
    assertNotEquals<Any>(li, listOf(1L, 2L))
    assertContentEquals(li, ln)
}
