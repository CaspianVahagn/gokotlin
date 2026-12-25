// P-502: `naturalOrder`, `reverseOrder`, `nullsFirst`, `nullsLast`, `CASE_INSENSITIVE_ORDER`, `maxWith`, `maxOfWith`, `compareBy(a, b)`, a nullable sort key.
fun main() {
    println(listOf(3, 1, 2).sortedWith(naturalOrder()))
    println(listOf(3, 1, 2).sortedWith(reverseOrder()))
    println(listOf("b", null, "a").sortedWith(nullsFirst()))
    println(listOf("b", null, "a").sortedWith(nullsLast(naturalOrder())))
    println(listOf("b", "A").sortedWith(String.CASE_INSENSITIVE_ORDER))
    println(listOf(1 to "a", 2 to null).sortedBy { it.second })
    println(listOf("a", "bb").maxWith(compareBy { it.length }))
    println(listOf("a", "bb").maxWithOrNull(compareBy { it.length }))
    println(listOf("a", "bb").maxOfWith(naturalOrder()) { it })
    println(listOf("b1", "a1", "b0").sortedWith(compareBy({ it[0] }, { it[1] })))
}
