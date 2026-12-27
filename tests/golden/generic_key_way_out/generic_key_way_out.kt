// P-741, P-755: the ways out that the refusal of a generic key names, and the generic uses that stay
data class P(val k: Int)
class Keyed(val k: Int) : Exception("k") {
    override fun equals(other: Any?) = other is Keyed && other.k == k
    override fun hashCode() = k
}

fun anyKeys(xs: List<Any>): Int {
    val seen = linkedSetOf<Any>()
    for (x in xs) seen.add(x)
    return seen.size
}

fun counted(xs: List<Any?>): Int {
    val counts = linkedMapOf<Any?, Int>()
    for (x in xs) counts[x] = (counts[x] ?: 0) + 1
    return counts.size
}

fun <T> inList(xs: List<T>): Int {
    val seen = mutableListOf<T>()
    for (x in xs) if (x !in seen) seen.add(x)
    return seen.size
}

fun count(xs: List<Exception>): Int = xs.toSet().size
fun <T> size(xs: List<T>): Int = xs.toSet().size
fun <T> first(xs: List<T>): T = xs.first()

fun main() {
    val xs = listOf<Any>(P(1), P(1), listOf(1), listOf(1), 1.5, "a", "a", Double.NaN, Double.NaN, -0.0, 0.0, 1, 1L)
    println(anyKeys(xs))
    println(counted(xs + listOf<Any?>(null, null)))
    println(inList(xs))
    println(inList(listOf<Number>(1, 1, 1L, Double.NaN, Double.NaN)))
    println(inList(listOf<Comparable<*>>(1.5, 1.5, "a")))
    println(count(listOf(Keyed(1), Keyed(1))))
    println(inList<Exception>(listOf(Keyed(1), Keyed(1))))
    // no exception class below this type has an equals of its own
    val e = IllegalArgumentException("a")
    println(size<IllegalArgumentException>(listOf(e, e, IllegalArgumentException("a"))))
    println(size(listOf("a", "a")))
    println(first<Any>(xs))
}
