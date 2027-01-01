// P-870: `binarySearch(null)`: also in the result of an inlined `filter` or `map`, and with a null from a variable.
fun nul() = null
fun main() {
    println(listOf(1).filter { false }.binarySearch(null)); println(listOf(1, 2).binarySearch(null)); println(listOf<Int?>(null, 1).binarySearch(null)); println(listOf<Int?>(null, 1).binarySearch(1))
    println(listOf("a", "b").binarySearch(null)); val n = null; println(listOf("a").binarySearch(n)); println(listOf<String>().binarySearch(nul()))
    val s: String? = null; println(listOf("a").binarySearch(s)); val i: Int? = 2; println(listOf(1, 2).binarySearch(i)); println(listOf<Int>().binarySearch(null, 0, 0))
    println(emptyList<Nothing>().binarySearch(null)); println(listOf(1.5).binarySearch(null)); println(mutableListOf(1).binarySearch(null)); println(listOf<Double?>(null, 1.0).binarySearch(1.0))
    println(listOf(1).binarySearchBy(null) { it }); println(listOf(1).binarySearchBy(1) { it }); println(listOf(null).binarySearch(null)); println(listOf(null).filter { false }.binarySearch(null))
}
