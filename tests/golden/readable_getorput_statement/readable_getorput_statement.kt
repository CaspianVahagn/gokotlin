// P-337 (MK-30): `m.getOrPut(k) { v }` whose value is dropped is the put-if-absent alone, no `_ = m[k]` after it.

fun register(m: MutableMap<String, Int>, k: String) {
    m.getOrPut(k) { k.length }
}

fun count(m: MutableMap<String, MutableList<Int>>, k: String, v: Int): Int {
    val list = m.getOrPut(k) { mutableListOf() }
    list.add(v)
    return list.size
}

// a key that Go cannot compare is hashed (rt.HashMap): its reads are method calls, kept
fun registerKey(m: MutableMap<List<Int>, Int>, k: List<Int>) {
    m.getOrPut(k) { k.size }
}

fun main() {
    val m = HashMap<String, Int>()
    register(m, "abc")
    register(m, "abc")
    register(m, "de")
    println(m["abc"])
    println(m["de"])
    val lists = HashMap<String, MutableList<Int>>()
    println(count(lists, "x", 1))
    println(count(lists, "x", 2))
    println(count(lists, "y", 3))
    val keys = HashMap<List<Int>, Int>()
    registerKey(keys, listOf(7, 8))
    registerKey(keys, listOf(7, 8))
    println(keys[listOf(7, 8)])
    println(keys.size)
}
