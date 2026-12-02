// Q197: the iteration order of a Go map is random; `keys.sorted()` / `set.sorted()` give a stable order (`keys` and `values` are copies).
enum class Color { RED, GREEN }
fun main() {
    val m = mapOf("b" to 2, "a" to 1)
    println(m.keys.sorted())
    println(m.values.size)
    println(m.keys.size)
    for (k in m.keys.sorted()) println(k + m.getValue(k))
    println(setOf(3, 1, 2).sorted())
    println(setOf(Color.GREEN, Color.RED).sorted())
    println(emptySet<Int>().sorted() == listOf<Int>())
    println("a" in m.keys)
}
