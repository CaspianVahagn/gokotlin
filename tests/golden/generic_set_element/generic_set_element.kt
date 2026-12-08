fun <T> countDistinct(s: Set<T>): Int = s.size

fun <K> keys(m: Map<K, Int>): List<K> = m.keys.toList()

fun <T> dedupe(xs: List<T>): Set<T> {
    val out = mutableSetOf<T>()
    for (x in xs) out.add(x)
    return out
}

fun main() {
    println(countDistinct(setOf(1, 2, 3)))
    println(countDistinct(setOf("a")))
    println(keys(mapOf("x" to 1)))
    println(dedupe(listOf(1, 1, 2)).size)
}
