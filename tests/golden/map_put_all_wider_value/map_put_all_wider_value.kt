// P-871: putAll of pairs whose key or value has a narrower type than the map, as the error of a spread in a map literal proposes it
interface Sh; class Sq : Sh { override fun toString() = "sq" }
fun main() {
    val a = mutableMapOf<String, Int?>("z" to null); a.putAll(listOf("a" to 1)); a.putAll(sequenceOf("d" to 4)); println(a.toList().sortedBy { it.first })
    val b = mutableMapOf<String, Sh>(); b.putAll(listOf("a" to Sq())); println(b); val sq = Sq(); b.putAll(listOf("b" to sq)); println(b["b"] === sq)
    val c = mutableMapOf<String, (Int) -> Int>(); c.putAll(listOf("a" to { x -> x + 1 })); println(c["a"]!!(2))
    val d = mutableMapOf<String, List<Any>>(); d.putAll(listOf("a" to listOf(1), "b" to emptyList())); println(d)
    val e = mutableMapOf<String, Any?>(); e.putAll(listOf<Pair<String, Int?>>("a" to 1, "b" to null)); println(e["b"] == null); println(e["a"] == 1); e.putAll(listOf("l" to 3L)); println(e["l"] is Long)
    val f = mutableMapOf<String, Long>(); f.putAll(listOf("a" to 1)); println(f)
    val g = mutableMapOf<String, MutableList<Int>>(); g.putAll(listOf("a" to mutableListOf())); g["a"]!!.add(1); println(g)
    val h: MutableMap<in String, in Int> = mutableMapOf<String, Int>(); println(h.size)
}
