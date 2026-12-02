// Q199, ADR-0019: nullable collections in data classes, generics, `when`, safe calls of inline functions and top-level properties.
data class Box(val items: List<Int>?, val index: Map<String, Int>?)
class Holder<T>(val value: T?)

fun <T> orNull(x: T?): T? = x

fun total(xs: List<Int>?): Int {
    var sum = 0
    for (x in xs ?: emptyList()) sum += x
    return sum
}

fun describe(xs: List<Int>?): String = when (xs) {
    null -> "null"
    else -> "size ${xs.size}"
}

fun mapped(xs: List<Int>?): List<Int>? = xs?.map { it * 2 }

fun main() {
    val b = Box(listOf(1), null)
    println(b)
    println(b == Box(listOf(1), null))
    println(b == Box(null, null))
    println(b.hashCode() == Box(listOf(1), null).hashCode())
    println(b.copy(items = null))
    val h = Holder<List<Int>?>(null)
    println(h.value)
    println(Holder<List<Int>?>(listOf(2)).value)
    println(orNull<List<Int>?>(null))
    println(total(listOf(1, 2, 3)))
    println(total(null))
    println(describe(null))
    println(describe(listOf(1)))
    println(mapped(listOf(1, 2)))
    println(mapped(null))
    xs()
    val m = mutableMapOf<String, List<Int>?>()
    m["a"] = null
    m["b"] = listOf(1)
    println(m)
    println(m["a"])
    xs?.let { println(it) }
}
val xs: List<Int>? = null
fun xs() {
    xs?.let { println(it) }
    val y = xs
    xs?.forEach { println(it) }
    println(y?.isEmpty())
}
