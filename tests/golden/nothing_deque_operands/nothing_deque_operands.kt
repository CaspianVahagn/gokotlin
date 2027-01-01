// P-870: an `ArrayDeque<Nothing>` is an operand of every element type.
fun main() {
    println(ArrayDeque<Nothing>().plus(1.0)); println(ArrayDeque<Nothing>() + "a"); println(ArrayDeque<Nothing>() + listOf(1)); println(ArrayDeque<Nothing>() + setOf(1)); println(ArrayDeque<Nothing>() + arrayOf(1))
    println(ArrayDeque<Nothing>() + sequenceOf(1)); println(ArrayDeque<Nothing>() - listOf(1)); println(ArrayDeque<Nothing>().minus(1)); println(ArrayDeque<Nothing>() + ArrayDeque(listOf(1)))
    val e = ArrayDeque<Nothing>(); println(e.plus(1.0)); val x: List<Any> = e + 1; println(x); println(e.plusElement(1)); println(e.minusElement(1)); println(e.size); println(e.toList() + 1)
    println(ArrayDeque<Int>() + 1); println(ArrayDeque(listOf(1)).plus(2))
    println(e.isEmpty()); println(e.union(listOf(1)).size); println(e.map { it }); println(e.firstOrNull()); println(e.joinToString())
    val l = emptyList<Nothing>(); println(l + 1.0); val s = emptySet<Nothing>(); println((s + 1).size); println(setOf<Nothing>() + listOf(1)); val sq = emptySequence<Nothing>(); println((sq + 1).toList())
    println(mutableListOf<Nothing>() + 1)
    // the ways out of `asReversed()`
    val deque = ArrayDeque(listOf(1, 2, 3)); println(deque.reversed()); for (i in deque.size - 1 downTo 0) print(deque[i]); println()
}
