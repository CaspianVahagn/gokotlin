// P-18 (ADR-0024), P-129: a type parameter may be a map key or set element (`fun <T> countDistinct(items: Set<T>)` is `[T comparable]`, golden `generic_set_element`),
// but a data class or Pair key is a key struct inside a Set / Map, not `*Point`, so a call that instantiates such a parameter with one is reported where it is made.
// A plain list element is fine.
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
