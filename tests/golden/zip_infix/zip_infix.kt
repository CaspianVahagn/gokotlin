// P-642: `zip` without a transform is `infix`, and so are `then`, `thenDescending` of a Comparator and `compareTo` of a Comparable.

data class V(val n: Int) : Comparable<V> {
    override fun compareTo(other: V): Int = n - other.n
}

fun main() {
    val list = listOf(1, 2, 3)
    val other = listOf("a", "b")
    println(list zip other)
    println(setOf(1) zip other)
    println(list zip setOf("x"))
    println(arrayOf(1, 2) zip arrayOf("a", "b"))
    println(arrayOf(1, 2) zip other)
    println(list zip arrayOf("q"))
    println(intArrayOf(1, 2) zip intArrayOf(3, 4))
    println(intArrayOf(1, 2) zip other)
    println(intArrayOf(1, 2) zip arrayOf("z", "w"))
    println("abc" zip "de")
    println(sequenceOf(1, 2).zip(sequenceOf(3, 4)).toList())
    println((sequenceOf(1, 2) zip sequenceOf(5)).toList())
    val byLength = compareBy<String> { it.length }
    val natural = compareBy<String> { it }
    val words = listOf("bb", "a", "ccc", "aa")
    println(words.sortedWith(byLength then natural))
    println(words.sortedWith(byLength thenDescending natural))
    println(1 compareTo 2)
    println("b" compareTo "a")
    println(V(3) compareTo V(3))
    println(V(1).compareTo(V(4)))
}
