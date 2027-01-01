// P-871: the ways out of spread_element_type_unsupported and spread_in_map_literal_unsupported
fun count(vararg ps: Pair<String, Any>) = ps.size

fun main() {
    val ps = arrayOf("a" to 1)
    val lists = arrayOf(listOf(1))
    println(count(*ps.map<Pair<String, Int>, Pair<String, Any>> { it }.toTypedArray()))
    println(listOf<List<Any>>(*lists.map<List<Int>, List<Any>> { it.map<Int, Any> { it } }.toTypedArray()))
    val m = mutableMapOf<String, Any>("z" to "q")
    m.putAll(ps)
    println(m.size)
    println(m["a"])
    val n = mutableMapOf<String, Any?>("z" to null)
    n.putAll(ps)
    println("${n["a"]} ${n["z"]}")
    val boxes = mutableMapOf<String, Int?>("z" to null)
    boxes.putAll(listOf("a" to 1))
    println("${boxes["a"]} ${boxes["z"]} ${boxes.size}")
}
