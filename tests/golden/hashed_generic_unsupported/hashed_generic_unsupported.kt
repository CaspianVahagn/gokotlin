// P-25 (ADR-0043): a Set / Map stored by hashCode / equals (an rt.HashSet / rt.HashMap) is for concrete code: a generic declaration over its key type is
// reported (its Go type is a Go map for a plain K), as is an operation that has no hashed form.
fun <K> size(s: Set<K>): Int = s.size

fun <K, V> countOf(m: Map<K, V>): Int = m.size

class Tag(val name: String) {
    override fun equals(other: Any?): Boolean = other is Tag
    override fun hashCode(): Int = 1
}

fun main() {
    println(size(setOf(1, 2)))
    println(size(setOf(listOf(1), listOf(2))))
    println(countOf(mapOf(Tag("a") to 1)))
    println(setOf(listOf(1)).hashCode())
    val sorted = setOf(1.5, 0.5).sorted()
}
