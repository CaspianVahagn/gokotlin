// P-506: the functions of the stdlib on linked maps, sets and their views; the output is the one of JVM Kotlin
data class U(val name: String, val age: Int)
class Box<K, V>(val m: LinkedHashMap<K, V>) { fun put(k: K, v: V): V? = m.put(k, v); fun all(): List<K> = m.keys.toList() }
fun <T> dedup(xs: List<T>): LinkedHashSet<T> { val r = LinkedHashSet<T>(); for (x in xs) r.add(x); return r }
fun LinkedHashMap<String, Int>.bump(k: String) { this[k] = (this[k] ?: 0) + 1 }
fun <K, V> LinkedHashMap<K, V>.lastKey(): K? { var r: K? = null; for (k in keys) r = k; return r }
fun iter(xs: Iterable<Int>): Int = xs.sum()
fun iterN(xs: Iterable<Int>?): Int = xs?.sum() ?: -1
inline fun <K, V> LinkedHashMap<K, V>.each(f: (K, V) -> Unit) { for ((k, v) in this) f(k, v) }
fun maybe(b: Boolean): LinkedHashMap<String, Int>? = if (b) linkedMapOf("a" to 1) else null
fun side(s: String): String { print("$s "); return s }
typealias Reg = LinkedHashMap<String, (Int) -> Int>

fun main() {
    val m = linkedMapOf("z" to 1, "a" to 2, "m" to 3)
    val s = linkedSetOf("z", "a", "m")
    println(s + "b" == setOf("z", "a", "m", "b")); println((s - "z").size); println((s + listOf("q")).size); println((s union setOf("w")).size); println((s intersect setOf("a", "m")).size); println((s subtract setOf("a")).size)
    println((m + ("b" to 1)).size); println((m + mapOf("c" to 1)).size); println((m - "z") == mapOf("a" to 2, "m" to 3)); println((mapOf("c" to 1) + m).size); println((m - listOf("z", "a")).keys)
    println(m.filter { it.value > 1 } == mapOf("a" to 2, "m" to 3)); println(m.mapValues { it.value * 2 }["m"]); println(m.mapKeys { it.key + "!" }["a!"]); println(m.filterKeys { it != "a" }.size)
    println(m.filterTo(linkedMapOf()) { it.value != 2 }); println(m.mapValuesTo(linkedMapOf()) { it.value * 10 }); println(m.mapKeysTo(LinkedHashMap()) { it.key.uppercase() }); println(m.toMap(linkedMapOf()))
    println(m.any { it.value == 3 }); println(m.all { it.value > 0 }); println(m.none { it.key == "q" }); println(m.count { it.value > 1 });
    println(m.maxBy { it.value }.key); println(m.minByOrNull { it.value }?.key); println(m.entries.sumOf { it.value }); println(m.entries.first()); println(m.entries.toList()); println(m.keys.toSet().size)
    println(m.flatMap { listOf(it.key, it.key) }); println(m.mapNotNull { if (it.value > 1) it.key else null }); m.forEach { println(it.key) }; m.forEach { (k, v) -> println("$k:$v") }; m.onEach { print(it.value) }; println()
    println(m.entries.sortedBy { it.value }.map { it.key }); println(m.entries.sortedByDescending { it.value }.joinToString { "${it.key}=${it.value}" }); println(m.keys.sorted()); println(m.values.max()); println(m.keys.joinToString("/")); println(m.toList().first())
    println(m.keys.withIndex().map { (i, k) -> "$i$k" }); for ((i, e) in m.entries.withIndex()) println("$i ${e.key}"); for ((i, x) in s.withIndex()) println("$i$x")
    println(s.indexOf("m")); println(s.elementAt(1)); println(s.first { it != "z" }); println(s.firstOrNull()); println(s.lastOrNull()); println(s.single { it == "a" }); println(s.contains("z")); println("k" in s); println(s.containsAll(listOf("z", "a"))); println(s.containsAll(setOf("nope")))
    println(s.asSequence().map { it + it }.toList()); println(s.zip(listOf(1, 2, 3))); println(s.chunked(2)); println(s.reversed()); println(s.partition { it < "n" }); println(s.groupBy { it.length }); println(s.associateWith { it.length }.size); println(s.toMutableList()); println(s.toTypedArray().size); println(s.fold("") { a, b -> a + b }); println(s.minOrNull()); println(s.distinct()); println(s.drop(1)); println(s.take(2)); println(s.count { it > "b" })
    println(m.asSequence().map { it.key }.toList())
    val b = Box(linkedMapOf<Int, String>()); println(b.put(2, "x")); println(b.put(1, "y")); println(b.put(2, "w")); println(b.all()); println(b.m)
    println(dedup(listOf(3, 1, 3, 2, 1))); println(dedup(listOf("b", "a", "b")))
    m.bump("a"); m.bump("new"); println(m); println(m.lastKey()); println(linkedMapOf<Int, Int>().lastKey())
    println(iter(linkedSetOf(4, 5))); println(iterN(linkedSetOf(4, 5))); println(iterN(null)); println(iter(linkedMapOf(1 to 2, 3 to 4).keys)); println(iter(linkedMapOf(1 to 2, 3 to 4).values))
    val nk: LinkedHashSet<Int>? = null; println(iterN(nk)); println(iterN(maybe(false)?.values)); println(iterN(maybe(true)?.values))
    m.each { k, v -> print("$k$v ") }; println()
    println(maybe(true)?.get("a")); println(maybe(false)?.get("a")); println(maybe(false)?.size); println(maybe(false).isNullOrEmpty()); println(maybe(true).isNullOrEmpty()); println(maybe(false).orEmpty()); println(maybe(false) == null); println(maybe(false) == maybe(false)); println(maybe(true) == maybe(true)); println(maybe(true) == maybe(false))
    println("${maybe(false)} ${maybe(true)} $s ${m.keys} ${m.values}")
    val reg: Reg = linkedMapOf(); reg["x"] = { it + 1 }; reg["w"] = { it * 2 }; for ((k, f) in reg) println(k + f(10)); println(reg["x"]?.invoke(1))
    val us = linkedMapOf<String, U>(); us["b"] = U("b", 1); us["a"] = U("a", 2); println(us["b"]?.age); println(us["q"]?.age); println(us.values.map { it.name }); println(us); println(us.containsValue(U("a", 2)))
    val ls = linkedMapOf<String, MutableList<Int>>(); ls.getOrPut("b") { mutableListOf() }.add(1); ls.getOrPut("a") { mutableListOf() }.add(2); ls.getOrPut("b") { mutableListOf() } += 3; println(ls); println(ls["b"]!!.size)
    val nested = linkedMapOf("o" to linkedMapOf("i" to linkedSetOf(2, 1))); println(nested); nested["o"]!!["i"]!!.add(0); println(nested["o"]?.get("i")); nested["p"] = linkedMapOf(); println(nested)
    val lm2 = m.apply { put("end", 1) }; println(lm2 === m); println(m.also { it.remove("end") }.size); with(m) { println(size); println(keys) }
    val lst = listOf(linkedMapOf(1 to 2), linkedMapOf(2 to 1)); println(lst); println(lst[0] == linkedMapOf(1 to 2)); println(lst.contains(linkedMapOf(2 to 1)))
    val any: Any = m; println((any as LinkedHashMap<String, Int>)["a"]); val any2: Any = m; println(any2 as? LinkedHashMap<String, Int> != null); println(any2 as? LinkedHashSet<Int> == null)
    val anyS: Any? = s; println(anyS == linkedSetOf("a", "m", "z")); println(listOf<Any>(m, s, 1))
    linkedMapOf(side("k1") to side("v1"), side("k2") to side("v2")).put(side("k3"), side("v3")); println()
    println(m.ifEmpty { linkedMapOf("d" to 0) }.size); println(linkedMapOf<String, Int>().ifEmpty { linkedMapOf("d" to 0) }); println(linkedSetOf<Int>().ifEmpty { linkedSetOf(1) })
    val (first, second) = m.keys.toList(); println(first + second)
    println(m.values.toList()); println(m.values.contains(2)); println(m.keys.contains("z")); println(m.keys == setOf("z", "a", "m", "new")); println(m.keys == linkedMapOf("z" to 0, "a" to 0, "m" to 0, "new" to 0).keys); println(m.entries.size)
    println(m.maxOf { it.value }); println(m.minOf { it.value }); println(m.firstNotNullOfOrNull { if (it.value > 1) it.key else null })
    println(linkedMapOf(1 to "a").hashCode() == mapOf(1 to "a").hashCode()); println(linkedSetOf(1, 2).hashCode() == setOf(2, 1).hashCode()); println(linkedMapOf(linkedSetOf(1) to 1).size)
    println(HashMap(m) == m); println(HashSet(s) == s); println(ArrayList(s)); println(ArrayList(m.values)); println(m.values.toIntArray().size); println(m.keys.toTypedArray().joinToString()); println(m.values.isNotEmpty()); println(m.values.containsAll(listOf(1, 2))); println(buildList { addAll(s) }); println(buildSet { addAll(s) } == s); val dst = mutableListOf("0"); dst += s; dst.addAll(s); println(dst); val ms = mutableSetOf("0"); ms.addAll(s); ms += s; println(ms.size); val mm = mutableMapOf("0" to 0); mm.putAll(m); mm += m; println(mm.size); m.putAll(mapOf("0" to 0)); println(m); println(listOf("1") + s); println(setOf("1") + s == setOf("1", "z", "a", "m")); println(setOf("z", "k") - s)
}
