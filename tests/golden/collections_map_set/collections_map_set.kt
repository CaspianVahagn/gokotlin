// D14: Go map iteration order is unspecified, so nothing here prints in iteration order: single entries, sums, lookups.

fun main() {
    // map literals: `a to b` is the entry, no Pair exists at run time
    val ages = mapOf("ann" to 31, "bob" to 25)
    println(ages.size)
    println(ages.getOrDefault("ann", 0))
    println(ages.getOrDefault("zed", -1))
    println(ages.containsKey("bob"))
    println(ages.containsKey("zed"))
    println(ages.isEmpty())
    println(ages.getValue("bob"))

    val single = mapOf(1 to "one")
    println(single.getValue(1))
    val nothing = emptyMap<String, Int>()
    println(nothing.size)

    // mutable maps
    val counts = mutableMapOf<String, Int>()
    counts["a"] = 1
    counts["b"] = 2
    counts["a"] = 10
    println(counts.getOrDefault("a", 0) + counts.getOrDefault("b", 0))
    counts.remove("b")
    println(counts.size)
    println(counts.getOrPut("c") { 3 })
    println(counts.getOrPut("c") { 99 })
    println(counts.size)
    counts.clear()
    println(counts.isEmpty())

    // a map that is filled by a function
    val groups = mutableMapOf<Int, MutableList<String>>()
    for (w in listOf("a", "bb", "cc", "d")) {
        val key = if (w == "a" || w == "d") 1 else 2
        groups.getOrPut(key) { mutableListOf() }.add(w)
    }
    println(groups.getValue(1).size)
    println(groups.getValue(2).size)

    // sets
    val s = setOf(3, 1, 3, 2)
    println(s.size)
    println(2 in s)
    println(5 in s)
    val empty = emptySet<Int>()
    println(empty.isEmpty())
    val seen = mutableSetOf(1)
    seen.add(2)
    seen.add(2)
    println(seen.size)
    seen.remove(1)
    println(1 in seen)
    seen.clear()
    println(seen.size)

    // builders
    val squares = buildMap {
        for (i in 1..3) {
            put(i, i * i)
        }
    }
    println(squares.getValue(3))
    println(squares.size)
}
