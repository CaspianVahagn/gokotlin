// Q207: Map.entries, Map.forEach; map order only through sorted forms.
fun main() {
    val ages = mapOf("bob" to 30, "amy" to 25, "cid" to 41)
    for ((name, age) in ages.entries.sortedBy { it.key }) {
        println("$name=$age")
    }
    println(ages.entries.size)
    println(ages.entries.map { it.value }.sorted())
    println(ages.entries.filter { it.value > 26 }.map { it.key }.sorted())
    val lines = mutableListOf<String>()
    ages.forEach { (k, v) -> lines.add("$k:$v") }
    println(lines.sorted())
    var sum = 0
    ages.forEach { e -> sum += e.value }
    println(sum)
    println(ages.keys.sorted())
    val zero = 0.0
    val nan = zero / zero
    println(ages.values.size)
    println(ages.values.sorted())
    println(ages.values.toList().sorted().reversed())
    println(mapOf("x" to 2.5, "y" to nan, "z" to -1.0).values.sorted())
    println(emptyMap<String, Int>().entries.size)
    val counts = mutableMapOf<String, Int>()
    for (w in listOf("a", "b", "a")) counts[w] = (counts[w] ?: 0) + 1
    val out = mutableListOf<String>()
    counts.forEach { (k, v) -> out.add("$k x$v") }
    println(out.sorted())
}
