// P-870: the live view `asReversed()` of a deque does not exist; the message names the ways out, which the golden nothing_deque_operands runs.
fun main() {
    val deque = ArrayDeque(listOf(1, 2, 3))
    println(deque.reversed())
    for (i in deque.size - 1 downTo 0) println(deque[i])
    println(deque.asReversed())
    for (x in deque.asReversed()) println(x)
}
