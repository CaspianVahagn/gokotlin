// P-610: in-place sorting, the order and equality questions and contentHashCode of arrays; chunked / windowed with a transform. The output is that of JVM Kotlin.
@file:OptIn(ExperimentalStdlibApi::class)

import kotlin.random.Random

data class Item(val name: String, val size: Int)

fun main() {
    val a = arrayOf("bb", "a", "ccc", "aa")
    println(a.sortedArrayWith(compareBy<String> { it.length }.thenBy { it }).contentToString())
    println(a.contentToString())
    a.sortWith(compareByDescending { it })
    println(a.contentToString())
    a.sortBy { it.length }
    println(a.contentToString())
    a.sortByDescending { it.length }
    println(a.contentToString())
    val items = arrayOf(Item("b", 2), Item("a", 1), Item("c", 2))
    items.sortBy { it.size }
    println(items.contentToString())
    items.sortByDescending { it.name }
    println(items.contentToString())
    val d = arrayOf(2.0, Double.NaN, -1.0)
    d.sortBy { it }
    println(d.contentToString())
    println(listOf(d.isSorted(), d.isSortedDescending()))
    val ints = intArrayOf(1, 2, 2, 5)
    println(listOf(ints.isSorted(), ints.isSortedDescending(), ints.isSortedBy { -it }, ints.isSortedByDescending { -it }))
    println(listOf(intArrayOf().isSorted(), intArrayOf(1).isSorted(), a.isSorted(), a.isSortedWith(compareByDescending { it.length })))
    println(listOf(ints.isSortedWith(naturalOrder()), doubleArrayOf(0.0, -0.0).isSorted(), doubleArrayOf(-0.0, 0.0).isSorted(), doubleArrayOf(Double.NaN, 1.0).isSorted()))
    println(listOf(charArrayOf('a', 'b').isSorted(), booleanArrayOf(false, true).isSorted(), longArrayOf(2L, 1L).isSorted(), floatArrayOf(1f, 2f).isSorted()))
    println(listOf(ints.allEqual(), intArrayOf(3, 3).allEqual(), intArrayOf().allEqual(), arrayOf("x", "x").allEqual(), a.allEqualBy { it.length }, ints.allEqualBy { it > 0 }))
    println(listOf(doubleArrayOf(Double.NaN, Double.NaN).allEqual(), arrayOf(Double.NaN, Double.NaN).allEqual(), doubleArrayOf(0.0, -0.0).allEqual()))
    println(listOf(ints.contentHashCode(), intArrayOf().contentHashCode(), arrayOf("ab", "c").contentHashCode(), booleanArrayOf(true, false).contentHashCode(), charArrayOf('x').contentHashCode()))
    println(arrayOf(Item("b", 2)).contentHashCode() == arrayOf(Item("b", 2)).contentHashCode())
    val s = "hello"
    val t = "help"
    println(s.last().code - t.last().code)
    println(s.first().code + s.last().code)
    println("abcd".chunked(2) { it.toString() })
    println("abcd".windowed(2) { it.toString().uppercase() })
    println(listOf(1, 2, 3).shuffled().size)
    println(listOf(1, 2, 3).random() > 0)
    println((1..5).random(Random) in 1..5)
    println("abc".random() in "abc")
    println(arrayOf(1).random())
}
