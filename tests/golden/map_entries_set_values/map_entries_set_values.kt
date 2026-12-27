data class D(val x: Int)
class P(val x: Int)
fun <K, V> show(s: Collection<Map.Entry<K, V>>) = s.map { "${it.key}=${it.value}" }.sorted().toString() + s.size
fun <K, V> all(tag: String, m: Map<K, V>, n: Map<K, V>) {
    println(tag + " plus " + show(m.entries + n.entries))
    println(tag + " self " + show(m.entries + m.entries))
    println(tag + " minus " + show(m.entries - n.entries))
    println(tag + " and " + show(m.entries intersect n.entries))
    println(tag + " eq " + (m.entries + n.entries == n.entries + m.entries) + (m.entries + n.entries == m.entries))
}
fun main() {
    all("list", mapOf("a" to listOf(1), "b" to listOf(2)), mapOf("a" to listOf(1), "b" to listOf(3)))
    all("data", mapOf("a" to D(1), "b" to D(2)), mapOf("a" to D(1), "b" to D(3)))
    run { val x = mapOf(D(1) to 1); val y = mapOf(D(1) to 2); println(show(x.entries + y.entries) + show(x.entries + x.entries)) }
    all("nan", mapOf("a" to Double.NaN, "b" to 0.0), mapOf("a" to Double.NaN, "b" to -0.0))
    all("null", mapOf<String, Int?>("a" to null, "b" to 2), mapOf<String, Int?>("a" to null, "b" to null))
    all("empty", mapOf<Int, Int>(), mapOf<Int, Int>())
    all("emptyL", mapOf(1 to 1), mapOf<Int, Int>())
    all("ident", mapOf("a" to P(1).let { p -> 1 }), mutableMapOf("a" to 1))
    val lm = linkedMapOf("z" to 1, "a" to 2)
    println((lm.entries + lm.entries).map { it.key })
    println((lm.entries + mapOf("z" to 5).entries).map { it.key + it.value })
    println((lm.entries - lm.entries).size)
    val g = mapOf("a" to listOf(1)).entries + mapOf("a" to listOf(1)).entries
    println(g)
    println(g.toString().length)
    val s: Any = mapOf("a" to 1).entries + mapOf("b" to 2).entries
    val t: Any = mapOf("b" to 2).entries + mapOf("a" to 1).entries
    println(s == t)
    for ((k, v) in mapOf("a" to 1).entries + mapOf("a" to 1).entries) println("$k$v")
    mapOf("a" to 1).let { m -> (m.entries + m.entries).forEach { println(it.key) } }
}
