// P-808: an `IndexedValue` is no key of a set or a map; everything else on `withIndex()` compiles (with_index_calls)
fun main() {
    val xs = listOf(3, 1, 2)
    println(xs.withIndex().toSet().size)
    println(xs.withIndex().distinct().size)
    println(xs.withIndex().associateWith { it.value }.size)
}
