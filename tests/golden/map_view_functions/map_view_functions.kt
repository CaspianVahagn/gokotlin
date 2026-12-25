// P-497: a map and its views `keys`, `values`, `entries` are walked in place: no slice of the entries is made for a loop that only reads them
enum class Color(val weight: Int) { RED(3), GREEN(1), BLUE(2) }

class Bag(val counts: MutableMap<String, Int>) {
    fun total() = counts.values.sum()

    fun several() = counts.entries.filter { it.value > 1 }.map { it.key }.sorted()

    fun top() = counts.maxByOrNull { it.value }?.key
}

fun load(): Map<String, Int> {
    print("load ")
    return mapOf("a" to 1)
}

fun main() {
    val m = mapOf(1 to 5, 2 to 9, 3 to 7)
    println(m.maxByOrNull { it.value })
    println(m.minBy { it.value }.key)
    println(m.maxOf { it.key + it.value })
    println(m.entries.maxByOrNull { it.value }?.key)
    println(emptyMap<Int, Int>().maxByOrNull { it.value })
    println(emptyMap<Int, Int>().maxOfOrNull { it.value })
    println(m.values.max())
    println(m.values.average())
    println(m.values.fold(0) { a, b -> a + b })
    println(m.values.any { it > 8 })
    println(m.keys.sum())
    println(m.keys.first { it == 2 })
    println(m.entries.sumOf { it.key * it.value })
    println(m.entries.any { (k, v) -> k == 3 && v == 7 })
    println(m.entries.sortedBy { it.value }.map { it.key })
    println(m.entries.sortedByDescending { it.key }.first())
    println(m.entries.associate { it.value to it.key }.getValue(9))
    println("${m.getOrElse(9) { -1 }} ${m.getOrElse(1) { -1 }}")
    println(m - listOf(1, 2))
    println(m.firstNotNullOfOrNull { (k, v) -> if (v == 7) k else null })
    println(load().keys.first())
    println(load().values.toList())
    println(load().entries.single())
    val grown = mutableMapOf(1 to 2)
    grown += 3 to 4
    grown.putAll(mapOf(5 to 6))
    grown += mapOf(7 to 8)
    println(grown.entries.map { it.key + it.value }.sorted())
    val later = grown.entries.map { e -> { e.key } }
    println(later.map { it() }.sorted())
    var current = m
    println(current.values.count {
        current = emptyMap()
        it > 0
    })
    val bag = Bag(mutableMapOf("x" to 1, "y" to 2, "z" to 3))
    println("${bag.total()} ${bag.several()} ${bag.top()}")
    println(Color.entries.maxBy { it.weight })
    println(Color.entries.filter { it.weight > 1 }.map { it.name })
}
