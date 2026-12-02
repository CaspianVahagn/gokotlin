data class P(val x: Int)

fun swap(p: Pair<Int, String>): Pair<String, Int> = Pair(p.second, p.first)

fun minMax(xs: List<Int>): Pair<Int, Int> {
    var lo = xs[0]
    var hi = xs[0]
    for (x in xs) {
        if (x < lo) lo = x
        if (x > hi) hi = x
    }
    return lo to hi
}

fun find(k: Int): Pair<Int, String>? = if (k > 0) k to "found" else null

fun main() {
    val p = Pair(1, 2)
    println(p)
    println(1 to "x")
    println(Pair(1, 2) == Pair(1, 2))
    println(Pair(1, 2) == Pair(1, 3))
    println(p.first + p.second)
    println(swap(3 to "three"))
    println(minMax(listOf(4, 9, 2, 7)))
    val t = Triple(1, "two", 3.0)
    println(t)
    println(t.first)
    println(t.third)
    println(t == Triple(1, "two", 3.0))
    println(p.copy(second = 5))
    println(Triple("a", "b", "c").copy(third = "z"))
    println(Pair(1, 2).toList().size)
    println(Triple(1, 2, 3).toList().size)
    println("pair: $p")
    val nested = Pair(Pair(1, 2), "n")
    println(nested)
    println(nested == Pair(Pair(1, 2), "n"))
    val n: Pair<Int, String?> = Pair(1, null)
    println(n)
    println(find(2))
    println(find(0))
    println(find(0) == null)
    println(find(1) == find(1))
    val ps = listOf(1 to "a", 2 to "b")
    println(ps.size)
    val any: Any = Pair(1, 2)
    println(any == Pair(1, 2))
}
