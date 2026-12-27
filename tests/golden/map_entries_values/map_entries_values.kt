// P-767: the entries of a map as a value of its own type: in a generic class, a list, a pair, a property or a `Collection` they are equal to the entries of another map in any order
class Key<V>(val value: V)
data class Box<T>(val v: T)
interface HasEntries { fun es(): Collection<Map.Entry<Int, String>>; val ps: Collection<Map.Entry<Int, String>> }
class Impl(val m: Map<Int, String>) : HasEntries { override fun es() = m.entries; override val ps = m.entries }
class Impl2(val m: Map<Int, String>) : HasEntries { override fun es(): Collection<Map.Entry<Int, String>> = m.entries.toList(); override val ps: Collection<Map.Entry<Int, String>> get() = m.entries.toList() }
fun big(shift: Int): Map<Int, String> { val m = mutableMapOf<Int, String>(); for (i in 0 until 40) { val k = (i + shift) % 40; m[k] = "v$k" }; return m }
fun wide(shift: Int): Map<Int, Any> { val m = mutableMapOf<Int, Any>(); for (i in 0 until 40) { val k = (i + shift) % 40; m[k] = "v$k" }; return m }
data class P(val x: Int, val y: Int)
fun <T> same(a: T, b: T) = a == b
fun <K, V> size(es: Collection<Map.Entry<K, V>>) = es.size
fun <K, V> keyed(m: Map<K, V>): Key<Collection<Map.Entry<K, V>>> = Key(m.entries)
fun <K, V> keyed2(m: Map<K, V>) = Key(m.entries)
fun total(es: Iterable<Map.Entry<Int, String>>): Int { var n = 0; for (e in es) n += e.key; return n }
fun maybe(m: Map<Int, String>?): Collection<Map.Entry<Int, String>>? = m?.entries
fun list(xs: List<Collection<Map.Entry<Int, String>>>) = xs.sumOf { it.size }
val top = big(1).entries
val topC: Collection<Map.Entry<Int, String>> = big(2).entries
val topL: Collection<Map.Entry<Int, String>> = big(2).entries.sortedBy { it.key }
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
fun areas(es: Collection<Map.Entry<String, Shape>>) = es.sumOf { it.value.area() }
class Holder(m: Map<Int, String>) { val es = m.entries; var c: Collection<Map.Entry<Int, String>> = m.entries }
fun main() {
    val one = mapOf(1 to "a")
    println(listOf(Key(one.entries), Key(one.entries)).size)
    println(Key(one.entries).value)
    val m = big(0); val n = big(7)
    println(listOf(Box(m.entries), Box(n.entries)).let { it[0] == it[1] })
    val c: Collection<Map.Entry<Int, String>> = m.entries
    val l: Collection<Map.Entry<Int, String>> = m.entries.sortedBy { it.key }
    val l2: Collection<Map.Entry<Int, String>> = m.entries.sortedByDescending { it.key }
    println(l == l2)
    println(c == l)
    println(l == c)
    println(listOf(Key(c), Key(l), Key(m.entries)).map { it.value.size })
    val ks: List<Key<Collection<Map.Entry<Int, String>>>> = listOf(Key(c), Key(l), Key(m.entries), Key(top), Key(topC), Key(topL))
    println(ks.map { it.value.size })
    println(listOf<Box<Collection<Map.Entry<Int, String>>>>(Box(c), Box(topC), Box(n.entries)).let { it[0] == it[1] && it[1] == it[2] })
    println((topC == top).toString() + (topC == c))
    var v = m.entries
    v = n.entries
    println(v.sumOf { it.key } + v.size + v.first().value.length.coerceAtLeast(9))
    println(size(m.entries) + size(l) + total(m.entries) + total(l) + total(c))
    println(listOf(keyed(m), keyed2(m).let { Key<Collection<Map.Entry<Int, String>>>(it.value) }).map { it.value.count { e -> e.key > 3 } })
    println(keyed2(m).value == n.entries)
    val i: HasEntries = Impl(m); val j: HasEntries = Impl(n); val k: HasEntries = Impl2(m)
    println((i.es() == j.es()).toString() + (i.ps == j.ps) + (Impl(m).es() == Impl(n).es()) + k.ps.size)
    println(maybe(null) == null)
    println(maybe(m) == maybe(n))
    println(maybe(null) as Any? == null)
    println((maybe(m) as Any?) == (n.entries as Any?))
    println(listOf(maybe(null), maybe(m)).map { it?.size })
    val ms = listOf(m, n)
    val es = ms.map { it.entries }
    println(list(es))
    println(es[0] == es[1])
    println(list(ms.map { it.entries.toList() }))
    val named = ms.associate { it.size to it.entries }
    println(named.getValue(40).size)
    val byName: Map<Int, Collection<Map.Entry<Int, String>>> = named
    println(byName.getValue(40) == m.entries)
    val pr = m.entries to 1
    val pr2: Pair<Collection<Map.Entry<Int, String>>, Int> = pr
    println(pr2 == (n.entries to 1))
    println(same(m.entries, n.entries))
    println(same<Any>(m.entries, n.entries))
    println(same(m.entries, wide(3).entries))
    println(m.entries == wide(5).entries)
    val pm = mapOf(P(1, 2) to "a", P(3, 4) to "b"); val pn = mapOf(P(3, 4) to "b", P(1, 2) to "a")
    println(listOf(Key(pm.entries), Key(pn.entries)).let { it[0].value == it[1].value })
    val hm = mapOf(listOf(1) to "a", listOf(2) to "b"); val hn = mapOf(listOf(2) to "b", listOf(1) to "a")
    println(listOf(Key(hm.entries), Key(hn.entries)).let { it[0].value == it[1].value })
    println(m.entries.map { it.key }.sorted().take(3))
    println(m.entries.filter { it.key > 37 }.map { it.value }.sorted())
    println(m.entries.contains(n.entries.first { it.key == 3 }))
    println(m.entries.sortedByDescending { it.key }.take(2).joinToString { "${it.key}=${it.value}" })
    println(m.entries.groupBy { it.key % 2 }.mapValues { it.value.size }.toList().sortedBy { it.first })
    for ((a, b) in one.entries) println("$a $b")
    for ((x, e) in one.entries.withIndex()) println("$x $e")
    println(one.entries.toMutableList().also { it.clear() }.isEmpty())
    println(one.entries.isNotEmpty().toString() + one.entries.isEmpty() + one.entries.joinToString() + one.entries.toString() + "${one.entries}")
    val f: () -> Collection<Map.Entry<Int, String>> = { m.entries }
    val g = { m.entries }
    val h: () -> Collection<Map.Entry<Int, String>> = g
    println((f() == n.entries).toString() + (h() == f()))
    println(m.entries.asSequence().map { it.key }.sum())
    val any: Any = m.entries
    println(any == m.entries.toList())
    println(m.entries.toList() as Any == any)
    val it0 = one.entries.iterator(); println(it0.hasNext().toString() + it0.next().value)
    println(m.entries.maxByOrNull { it.key }?.value + m.entries.minOf { it.key })
    println(m.entries.fold(0) { a, e -> a + e.key } + m.entries.sumOf { it.value.length })
    val mm = mutableMapOf("a" to 1); println(mm.entries == mapOf("a" to 1).entries); println(mm.entries.hashCode() == mapOf("a" to 1).entries.hashCode())
    println(areas(mapOf("a" to Sq(2), "b" to Sq(3)).entries))
    println((Holder(m).es == Holder(n).es).toString() + (Holder(m).c == Holder(n).c))
    println(listOf(m.entries) == listOf(n.entries))
    println(listOf(m.entries).hashCode() == listOf(n.entries).hashCode())
    val i1: Iterable<Map.Entry<Int, String>> = m.entries; val i2: Iterable<Map.Entry<Int, String>> = n.entries
    println(i1 == i2)
    var x: Collection<Map.Entry<Int, String>>? = null
    println(x?.size); x = m.entries; println(x == n.entries)
    var held: Collection<Map.Entry<Int, String>> = m.entries
    println(held == n.entries)
    held = held.filter { it.key > 37 }.sortedBy { it.key } // read as the list that it holds
    println(held[0].key)
    val parts = if (m.size > 1) m.entries else emptyList()
    println(parts.size + arrayOf(m.entries)[0].size + m.entries.toTypedArray().size)
}
