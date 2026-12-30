// P-828: an entry and an `IndexedValue` are copied in Go and have no identity, and the arrays in an entry would be compared by their elements.
data class Holder(
    val n: Int,
    val e: Map.Entry<Int, IntArray>?,
)

fun <V> generic(a: Map.Entry<Int, Array<V>>, b: Map.Entry<Int, Array<V>>) = a == b

fun main() {
    val a = mapOf(1 to 2).entries.first()
    println(a === a)
    val n: Map.Entry<Int, Int>? = a
    println(n !== a)
    val x = listOf(1).withIndex().first()
    println(x === x)
    val i = mapOf(1 to intArrayOf(1)).entries.first()
    println(i == i)
    val l = mapOf(1 to listOf(intArrayOf(1))).entries.first()
    println(l != l)
}
