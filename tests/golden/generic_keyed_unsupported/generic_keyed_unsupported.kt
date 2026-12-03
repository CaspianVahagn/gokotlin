// P-18 (ADR-0024): a type parameter is no map key or set element (its Go type is `T`, and a data class or Pair key is a key struct inside a Set / Map, not
// `*Point`), so a generic declaration over `Set<T>` / `Map<K, V>` is reported where it uses the parameter, however it is called. A plain list element is fine.
data class Point(val x: Int, val y: Int)

fun <T> countDistinct(items: Set<T>): Int = items.size

fun <K> sizeOf(m: Map<K, Int>): Int = m.size

fun <T> collect(items: List<T>): Int {
    val seen = mutableSetOf<T>()
    for (i in items) seen.add(i)
    return seen.size
}

class Registry<T> {
    val seen = mutableSetOf<T>()
}

fun <T> first(items: List<T>): T = items[0]

fun main() {
    println(countDistinct(setOf(Point(1, 2))))
    println(sizeOf(mapOf(Pair(1, 2) to 3)))
    println(collect(listOf(Point(1, 2))))
    println(Registry<Point>().seen.size)
    println(first(listOf(Point(1, 2))))
}
