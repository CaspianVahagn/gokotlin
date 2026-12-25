// P-506 (ADR-0060): a LinkedHashMap and a LinkedHashSet keep insertion order, for every kind of key; the output is the one of JVM Kotlin
enum class Color { RED, GREEN }
data class P(val x: Int, val y: String)
data class L(val xs: List<Int>)
class Id(val n: Int)

fun <K, V> firstKey(m: LinkedHashMap<K, V>): K = m.keys.first()
fun <T> count(xs: LinkedHashSet<T>): Int { var n = 0; for (x in xs) n++; return n }

class Cache {
    val m = linkedMapOf<String, Int>()
    fun touch(k: String) { val v = m.remove(k); if (v != null) m[k] = v }
}

fun main() {
    println(linkedMapOf("z" to 1, "a" to 2).keys.first())
    println(linkedSetOf(3, 1).first())
    println(LinkedHashSet<Int>().size)
    val m = linkedMapOf("z" to 1, "a" to 2)
    m["m"] = 3
    m["z"] = 10
    println(m)
    for ((k, v) in m) println("$k=$v")
    for (k in m.keys) println(k)
    for (v in m.values) println(v)
    for (e in m.entries) println("${e.key} ${e.value}")
    println(m.remove("z"))
    println(m.remove("q"))
    println(m.put("z", 5))
    println(m.put("z", 6))
    println(m)
    val keys = m.keys
    val values = m.values
    val entries = m.entries
    m["n"] = 9
    println(keys); println(values); println(entries)
    println(keys.size); println(values.size); println(entries.size)
    keys.remove("a")
    println(m)
    values.remove(9)
    println(m)
    println(m["m"]); println(m["none"]); println("m" in m); println(m.containsValue(3)); println(m.getOrDefault("x", 7)); println(m.getOrPut("x") { 8 }); println(m.getOrPut("x") { 9 })
    println(m.getValue("m"))
    try { m.getValue("nope") } catch (e: NoSuchElementException) { println(e.message) }
    val it = m.entries.iterator()
    while (it.hasNext()) { if (it.next().value == 3) it.remove() }
    println(m)
    val it2 = m.iterator()
    while (it2.hasNext()) { val e = it2.next(); if (e.key == "x") it2.remove() }
    println(m)
    for (k in m.keys) { m[k] = 100 }
    println(m)
    m += "p" to 1
    m += mapOf("q" to 2)
    m -= "p"
    println(m)
    println(m == mapOf("z" to 100, "q" to 2)); println(mapOf("q" to 2, "z" to 100) == m); println(m == linkedMapOf("q" to 2, "z" to 100)); println(m != linkedMapOf("q" to 3))
    println(m.hashCode() == mapOf("q" to 2, "z" to 100).hashCode())
    val s = linkedSetOf(5, 3, 9, 3)
    println(s); println(s.add(3)); println(s.add(1)); println(s.remove(5)); println(s.remove(50)); s.add(5); println(s)
    println(s == setOf(1, 3, 5, 9)); println(setOf(1, 3, 5, 9) == s)
    s += 7; s -= 3; s += listOf(3, 2); println(s)
    println(s.map { it * 2 }); println(s.filter { it > 2 }); println(s.joinToString("-")); println(s.last()); println(s.toList()); println(s.sorted())
    println(s.removeAll { it > 5 }); println(s); println(s.retainAll(listOf(1, 3))); println(s)
    println(m.map { (k, v) -> k + v }); println(m.toList()); println(m.entries.map { it.value }); println(m.values.sum())
    println(m.toMap() == m); println(m.toMutableMap().size)
    println(listOf("b", "a", "c").associateTo(linkedMapOf()) { it to it.length })
    println(listOf("bb", "a", "cc").groupByTo(linkedMapOf()) { it.length })
    println(listOf(3, 1, 2).toCollection(linkedSetOf())); println(listOf(3, 1, 2).mapTo(LinkedHashSet()) { it * 2 })
    println(LinkedHashMap(m)); println(LinkedHashMap<String, Int>(16)); println(LinkedHashSet(listOf(4, 2, 4))); println(LinkedHashSet<Int>(4).isEmpty())
    val dm = linkedMapOf(P(2, "b") to 1, P(1, "a") to 2)
    dm[P(2, "b")] = 5; println(dm); println(dm[P(1, "a")]); println(dm.keys.first().x)
    val lm = linkedMapOf(L(listOf(2)) to "x", L(listOf(1)) to "y"); lm[L(listOf(2))] = "z"; println(lm)
    val ds = linkedSetOf(0.0, -0.0, Double.NaN, Double.NaN, 1.5); println(ds); println(Double.NaN in ds)
    val ns = linkedSetOf<String?>("b", null, "a", null); println(ns); println(null in ns); println("a" in ns)
    val nm = linkedMapOf<String?, Int?>("b" to 1, null to null, "a" to 3); println(nm); println(nm[null]); println(nm["a"]); nm[null] = 4; println(nm)
    val em = linkedMapOf(Color.GREEN to 1, Color.RED to 2); println(em); println(em.keys)
    val ps = linkedSetOf(1 to "a", 0 to "b", 1 to "a"); println(ps)
    val id = Id(1); val im = linkedMapOf(id to 1); im[id] = 2; im[Id(1)] = 3; println(im.size)
    println(firstKey(m)); println(count(s))
    val c = Cache(); c.m["a"] = 1; c.m["b"] = 2; c.touch("a"); println(c.m)
    val a: Any = m; println(a); println(a is Int)
    println(m.isEmpty()); println(m.isNotEmpty()); m.clear(); println(m); println(m.isEmpty()); println(m.isNullOrEmpty())
    var nn: LinkedHashMap<String, Int>? = null; println(nn); println(nn?.size); nn = linkedMapOf("a" to 1); println(nn.size); println(nn)
}
