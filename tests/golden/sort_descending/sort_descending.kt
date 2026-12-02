// Q206 / Q207: sortedDescending, NaN placement of sorted() on a List<Double>, array reverse / sortDescending / min / max.
class Item(val n: Int) : Comparable<Item> {
    override fun compareTo(other: Item): Int = n.compareTo(other.n)
    override fun toString(): String = "Item($n)"
}

fun main() {
    val zero = 0.0
    val nan = zero / zero
    val ints = listOf(3, 1, 2, 3)
    println(ints.sortedDescending())
    println(ints)
    println(listOf("b", "c", "a").sortedDescending())
    println(emptyList<Int>().sortedDescending())
    println(listOf(2.5, nan, -1.0).sorted())
    println(listOf(2.5, nan, -1.0).sortedDescending())
    println(listOf(Item(2), Item(5), Item(1)).sortedDescending())

    val a = intArrayOf(4, 9, 2)
    a.reverse()
    println(a.contentToString())
    a.sortDescending()
    println(a.contentToString())
    println(a.min())
    println(a.max())
    val d = doubleArrayOf(1.5, -2.0, 0.5)
    d.sortDescending()
    println(d.contentToString())
    println(d.min())
    println(d.max())
    println(doubleArrayOf(1.0, nan, 3.0).min())
    println(doubleArrayOf(1.0, nan, 3.0).max())
    val names = arrayOf("pear", "apple", "fig")
    names.reverse()
    println(names.contentToString())
    names.sortDescending()
    println(names.contentToString())
    println(names.min())
    println(names.max())
    val longs = longArrayOf(7L, 3L)
    println(longs.max())
}
