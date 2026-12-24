// P-467: getOrPut puts the default for a missing key and for a null value, as Kotlin does.
class Box(val name: String)

data class Key(val id: Int)

var calls = 0

fun value(n: Int): Int? {
    calls++
    return n
}

fun name(m: MutableMap<String, Int>, k: String): Int {
    val n = m.getOrPut(k) { k.length }
    return n
}

fun tail(m: MutableMap<String, Int>, k: String) = m.getOrPut(k) { 7 }

fun nested(m: MutableMap<Int, MutableList<Int>>, k: Int, v: Int) {
    m.getOrPut(k) { mutableListOf() }.add(v)
}

fun <V> generic(m: MutableMap<String, V>, k: String, v: V): V = m.getOrPut(k) { v }

fun main() {
    val m = mutableMapOf<String, Int?>("a" to null)
    println(m.getOrPut("a") { 1 })
    println(m["a"])
    println(m.getOrPut("b") { value(2) })
    println(m.getOrPut("b") { value(3) })
    println(m.getOrPut("c") { null })
    println(m.getOrPut("c") { value(4) })
    println("$calls ${m.size}")

    val boxes = mutableMapOf<String, Box?>("x" to null)
    println(boxes.getOrPut("x") { Box("put") }?.name)
    println(boxes.getOrPut("x") { Box("again") }?.name)
    boxes.getOrPut("y") { null }
    println(boxes.getOrPut("y") { Box("y") }?.name)

    val plain = mutableMapOf("k" to 0)
    println(name(plain, "k"))
    println(name(plain, "other"))
    println(tail(plain, "other") + tail(plain, "new"))
    val lists = mutableMapOf<Int, MutableList<Int>>()
    nested(lists, 1, 2)
    nested(lists, 1, 3)
    println(lists)

    println(generic(m, "a", 9))
    println(generic(m, "d", null))
    println(generic(m, "d", 5))
    println(generic(plain, "k", 9))

    // the block may change the map: the key is read once, then the block runs, then the value is put
    val self = mutableMapOf<String, Int>()
    println(self.getOrPut("s") {
        self["s"] = 100
        self.size
    })
    println(self)

    // a key that Go cannot compare (rt.HashMap) and a data class key
    val hashed = mutableMapOf<List<Int>, Int?>(listOf(1) to null)
    println(hashed.getOrPut(listOf(1)) { 11 })
    println(hashed[listOf(1)])
    val keyed = mutableMapOf<Key, String?>(Key(1) to null)
    println(keyed.getOrPut(Key(1)) { "one" })
    println(keyed[Key(1)])
}
