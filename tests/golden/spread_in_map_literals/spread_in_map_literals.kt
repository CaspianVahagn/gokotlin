// P-871: a spread in the literal of a map: a later pair wins; the key and the value are converted where the map holds a wider type
data class K(val a: Int, val b: String)
fun e(s: String): String { println("e $s"); return s }
fun main() {
    val ps = arrayOf("a" to 1, "b" to 2, "a" to 3)
    val m: Map<String, Int> = mapOf(*ps); println(m.toSortedMap())
    val mm = mutableMapOf(*ps); mm["z"] = 1; println(mm.size); println(mm["a"])
    println(linkedMapOf(*ps)); println(linkedMapOf("b" to 9, *ps)); println(hashMapOf(*ps).size)
    println(mutableMapOf(e("z") to 0, *ps, e("b") to 5).toList().sortedBy { it.first })
    val wide: Map<String, Any> = mapOf(*ps); println(wide["a"])
    val wn: MutableMap<String, Int?> = mutableMapOf(*ps); wn["q"] = null; println(wn["a"]); println(wn.size)
    val kp = arrayOf(K(1, "a") to 1, K(1, "a") to 3); println(mapOf(*kp)[K(1, "a")]); println(mapOf(*kp).size)
    val lp = arrayOf(listOf(1) to "x"); println(mapOf(*lp)[listOf(1)]); println(mapOf(*lp))
    println(mapOf(*arrayOf<Pair<Int, Int>>()).isEmpty())
    val t = listOf("x" to 1).toTypedArray(); println(mapOf(*t))
    for ((k, v) in mapOf(*t)) println("$k $v")
}
fun <K, V> Map<K, V>.toSortedMap(): List<String> = map { "${it.key}=${it.value}" }.sorted()
