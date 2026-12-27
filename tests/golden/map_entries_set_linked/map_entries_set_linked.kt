data class D(val x: Int)
fun <K, V> show(s: Collection<Map.Entry<K, V>>) = s.map { "${it.key}=${it.value}" }.sorted().toString() + s.size
fun take(s: Collection<Map.Entry<String, Int>>) = s.size
fun both(m: Map<String, Int>) = m.entries + m.entries
class Box<T>(val t: T)
fun main() {
    val m = mapOf("a" to 1, "b" to 2)
    val d = mapOf("a" to 1.5)
    val x: Map<String, Number> = mapOf("a" to 1, "b" to 2)
    println(show(x.entries + d.entries))
    println(show(m.entries + d.entries))
    println(take(m.entries + m.entries))
    println(show(both(m)))
    println(Box(m.entries + m.entries).t.size)
    println(Box(m.entries + m.entries).t == m.entries)
    val l = listOf(m.entries + m.entries)
    println(l[0] == m.entries)
    println((m.entries + m.entries).distinct().size)
    val lm = linkedMapOf("z" to 1, "a" to 2)
    println(lm.entries.distinct().map { it.key })
    println((lm.entries + lm.entries.first()).map { it.key })
    println((lm.entries + lm.entries.toList()).map { it.key })
    println((lm.entries + lm.entries.toList().toTypedArray()).map { it.key })
    println((lm.entries + lm.entries.asSequence()).map { it.key })
    println((lm.entries.plusElement(lm.entries.first())).map { it.key })
    println((lm.entries - lm.entries.first()).map { it.key })
    println((lm.entries - lm.entries.toList().take(1)).map { it.key })
    println((lm.entries.minusElement(lm.entries.first())).map { it.key })
    println((lm.entries union mapOf("q" to 1).entries).map { it.key })
    println((lm.entries intersect mapOf("a" to 2).entries).map { it.key })
    println((lm.entries subtract mapOf("a" to 2).entries).map { it.key })
    println(lm.entries + mapOf("a" to 2).entries == lm.entries)
    println(lm.entries.size)
    for (e in lm.entries) println(e.key)
    var s = m.entries + m.entries
    s = s + d.entries.filter { false }.map { m.entries.first() }
    println(s.size)
    val ks = lm.keys + lm.keys
    println(ks.size)
    val vs = lm.values + lm.values
    println(vs.size)
}
