class K(val name: String, val n: Int)
class V(val v: Int) { override fun toString() = "V$v" }

class Bag { val xs = mutableListOf(1, 2, 3, 4, 5); var ys = mutableListOf("a", "bb", "ccc") }

fun keepBig(b: Bag) { b.xs.retainAll { x -> x > 2 } }
fun dropBig(b: Bag) { b.xs.removeAll { x -> x > 4 } }
fun keepLong(b: Bag): Boolean = b.ys.retainAll { it.length > 1 }
fun keepLocal(ys: MutableList<Int>, limit: Int) { ys.retainAll { y -> y > limit && y < 100 } }

fun top(ks: Set<K>): List<String> = ks.sortedByDescending { it.n }.map { it.name }
fun sortedSet(ks: Set<K>): List<K> = ks.sortedByDescending { it.n }
fun firstOf(ks: Set<K>): K = ks.first()
fun firstName(ks: Set<K>): String { val k = ks.first(); return k.name }
fun firstEntry(m: Map<String, Int>): Int { val e = m.entries.first(); return e.value }
fun singleValue(m: Map<String, Int>): Int = m.values.single()
fun sizes(g: Map<String, List<Int>>): Map<String, Int> = g.mapValues { it.value.size }
fun both(g: Map<String, List<Int>>): Map<String, String> = g.mapValues { (k, v) -> k + v.size }
fun entryKept(g: Map<String, Int>, out: MutableList<Map.Entry<String, Int>>): Map<String, Int> = g.mapValues { out.add(it); it.value }
fun entryKey(g: Map<String, Int>): Map<String, String> = g.mapKeys { it.key + "!" }.mapValues { it.key + it.value }
fun entryPrinted(g: Map<String, Int>): Map<String, String> = g.mapValues { "$it" }

data class Key(val a: Int, val b: Int)
fun keys(m: Map<Key, Int>): Int { var s = 0; for (k in m.keys) { s += k.a * k.b }; return s }
fun keysOf(m: Map<Key, Int>): Int { var s = 0; for ((k, v) in m) { s += k.a * v }; return s }
fun each(m: Map<Key, Int>): Int { var s = 0; m.forEach { (k, v) -> s += k.a + v }; return s }
fun ksum(s0: Set<Key>): Int = s0.sumOf { k -> k.a }

class Host {
    var log = ""
    private inline fun handled(action: () -> Unit) { action(); log += "." }
    fun press() = handled { log += "p" }
    fun move() = handled { log += "m" }
}

fun main() {
    val b = Bag(); keepBig(b); println(b.xs); dropBig(b); println(b.xs); println(keepLong(b)); println(b.ys)
    val l = mutableListOf(1, 50, 200); keepLocal(l, 2); println(l)
    val ks = setOf(K("a", 1), K("b", 3), K("c", 2))
    println(top(ks)); println(sortedSet(ks).map { it.n })
    val one = setOf(K("z", 1)); println(firstOf(one).name); println(firstName(one))
    println(firstEntry(mapOf("a" to 4))); println(singleValue(mapOf("a" to 5)))
    println(sizes(mapOf("a" to listOf(1, 2)))); println(both(mapOf("a" to listOf(1, 2))))
    val out = mutableListOf<Map.Entry<String, Int>>(); println(entryKept(mapOf("a" to 1), out)); println(out[0].key)
    println(entryKey(mapOf("a" to 1))); println(entryPrinted(mapOf("a" to 1)))
    val km = mapOf(Key(2, 3) to 4); println(keys(km)); println(keysOf(km)); println(each(km)); println(ksum(setOf(Key(7, 1))))
    try { println(singleValue(mapOf("a" to 5, "b" to 6))) } catch (e: IllegalArgumentException) { println(e.message) }
    try { println(singleValue(mutableMapOf())) } catch (e: NoSuchElementException) { println(e.message) }
    try { println(firstOf(setOf())) } catch (e: NoSuchElementException) { println(e.message) }
    val h = Host(); h.press(); h.move(); println(h.log)
}
