// P-25 (ADR-0043): rt.HashMap / rt.HashSet as fields, parameters, results and elements of other collections; the lookup forms of the Go-map version.
class Index {
    val rows = mutableMapOf<List<Int>, String>()
    var seen: Set<List<Int>> = emptySet()

    fun add(key: List<Int>, name: String) {
        rows[key] = name
        seen = seen + setOf(key)
    }
}

fun count(words: List<List<String>>): Map<List<String>, Int> {
    val counts = mutableMapOf<List<String>, Int>()
    for (w in words) {
        counts[w] = counts.getOrDefault(w, 0) + 1
    }
    return counts
}

fun describe(m: Map<List<String>, Int>): String {
    val parts = mutableListOf<String>()
    for ((k, v) in m) parts.add("${k.joinToString("+")}:$v")
    return parts.joinToString(",")
}

fun main() {
    val idx = Index()
    idx.add(listOf(1, 2), "a")
    idx.add(listOf(3), "b")
    idx.add(listOf(1, 2), "c")
    println(idx.rows)
    println(idx.seen.size)
    println(listOf(3) in idx.seen)
    if (listOf(9) !in idx.seen) println("no 9")
    println(describe(count(listOf(listOf("a"), listOf("b", "c"), listOf("a")))))

    val memo = mutableMapOf<List<Int>, Long>()
    fun fib(key: List<Int>): Long {
        val n = key[0]
        if (n < 2) return n.toLong()
        return memo.getOrPut(key) { fib(listOf(n - 1)) + fib(listOf(n - 2)) }
    }
    println(fib(listOf(40)))
    println(memo.size)

    val nested = listOf(setOf(listOf(1)), setOf(listOf(1, 2), listOf(3)))
    println(nested)
    println(nested[1].size)
    val byName: Map<String, Set<List<Int>>> = mapOf("x" to setOf(listOf(7)))
    println(byName["x"])
    println(byName.getValue("x").contains(listOf(7)))

    val maybe: Map<List<Int>, Int>? = if (idx.rows.size > 1) mapOf(listOf(0) to 1) else null
    println(maybe?.size)
    val cache = mutableMapOf<List<Int>, Int>()
    val v = cache[listOf(5)] ?: -1
    println(v)
    cache[listOf(5)] = 50
    println(cache[listOf(5)] ?: -1)
    val removed = cache.remove(listOf(5))
    println(removed)
    println(cache.isEmpty())
    for (k in idx.rows.keys) println(k)
    println(idx.rows.values.toList())
    println(idx.rows.hashCode() == mapOf(listOf(1, 2) to "c", listOf(3) to "b").hashCode())
}
