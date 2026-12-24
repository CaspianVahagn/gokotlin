// P-481: an array has no `equals` of its own: two arrays are equal only when they are the same one, also as an element of a list or a map or as a property.
data class Rows(val xs: List<IntArray>, val m: Map<String, IntArray>)

fun rows(x: IntArray): List<IntArray>? = listOf(x)

fun byName(x: IntArray): Map<String, IntArray>? = mapOf("a" to x)

fun main() {
    val i = intArrayOf(1)
    val j = intArrayOf(1)
    println("${listOf(i) == listOf(j)} ${listOf(i) == listOf(i)}")
    println("${listOf(i).contains(j)} ${listOf(i).contains(i)} ${j in listOf(i)}")
    println("${listOf(i).indexOf(j)} ${listOf(j, i).indexOf(i)} ${listOf(i, i).lastIndexOf(i)}")
    println("${mapOf("a" to i) == mapOf("a" to j)} ${mapOf("a" to i) == mapOf("a" to i)}")
    println("${Rows(listOf(i), mapOf()) == Rows(listOf(j), mapOf())} ${Rows(listOf(i), mapOf("a" to j)) == Rows(listOf(i), mapOf("a" to j))}")
    println("${arrayOf(i).contentEquals(arrayOf(j))} ${arrayOf(i).contentEquals(arrayOf(i))} ${i.contentEquals(j)}")
    val b = byteArrayOf(1)
    println("${listOf(b) == listOf(byteArrayOf(1))} ${listOf(b).contains(b)} ${listOf(b).indexOf(byteArrayOf(1))}")
    // operands that are read once, and `equals`
    println("${rows(i) == rows(j)} ${rows(i) == rows(i)} ${byName(i) == byName(j)} ${byName(i) == byName(i)}")
    println("${listOf(i).equals(listOf(j))} ${listOf(i).equals(listOf(i))} ${listOf(i).equals(rows(i))}")
}
