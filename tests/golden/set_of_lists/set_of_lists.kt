// P-25 (Q11, ADR-0043): a List is a Set element / Map key compared by its elements (an rt.HashSet / rt.HashMap, keys by hashCode and equals).
// The order of the elements is the order of insertion, so the output equals Kotlin's.
fun main() {
    val seen = mutableSetOf<List<Int>>()
    println(seen.add(listOf(1, 2)))
    println(seen.add(listOf(1, 2)))
    println(seen.add(listOf(2, 1)))
    println(seen.size)
    println(listOf(1, 2) in seen)
    println(listOf(3) in seen)
    println(seen.remove(listOf(2, 1)))
    println(seen)

    val paths = mutableMapOf<List<String>, Int>()
    paths[listOf("a", "b")] = 1
    paths[listOf("a", "c")] = 2
    paths[listOf("a", "b")] = 3
    println(paths.size)
    println(paths[listOf("a", "b")])
    println(paths[listOf("z")])
    println(paths.containsKey(listOf("a", "c")))
    println(paths.getOrDefault(listOf("q"), -1))
    println(paths.getValue(listOf("a", "c")))
    println(paths)
    for ((k, v) in paths) println("${k.joinToString("/")} -> $v")
    for (k in paths.keys) println(k.size)
    var total = 0
    for (v in paths.values) total += v
    println(total)
    println(paths.entries.map { it.key.size + it.value })
    paths.remove(listOf("a", "b"))
    println(paths.keys)

    val nums = listOf(listOf(3, 1, 2), listOf(1, 2, 3), listOf(5), listOf(2, 3, 1), listOf(4, 4))
    val groups = nums.groupBy { n -> n.sorted() }
    println(groups.size)
    println(groups[listOf(1, 2, 3)])
    val unique = nums.map { n -> n.sorted() }.toSet()
    println(unique.size)
    println(nums.map { n -> n.sorted() }.distinct().size)
    val sizes = groups.filter { it.value.size > 1 }.mapValues { it.value.size }
    println(sizes)

    println(setOf(listOf(1), listOf(1)) == setOf(listOf(1)))
    println(mapOf(listOf(1) to "x") == mapOf(listOf(1) to "x"))
    println(mapOf(listOf(1) to "x") == mapOf(listOf(2) to "x"))
    val doubles = mutableSetOf(0.0, 1.5)
    doubles.add(0.0)
    println(doubles.size)
    val pairs = setOf(Pair(1, listOf(2)), Pair(1, listOf(2)))
    println(pairs.size)
    val empty = HashSet<List<Int>>()
    println(empty.isEmpty())
    paths.clear()
    println(paths.isEmpty())
}
