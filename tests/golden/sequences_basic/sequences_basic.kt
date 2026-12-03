// P-06: Sequence<T> is Go's iter.Seq[T]: sources, lazy operators, `for` over a sequence (ADR-0023).
data class Point(val x: Int, val y: Int)

fun double(xs: Sequence<Int>): Sequence<Int> = xs.map { it * 2 }

fun main() {
    // sources
    println(sequenceOf(1, 2, 3).toList())
    println(emptySequence<Int>().toList())
    println(listOf("b", "a").asSequence().toList())
    println(setOf(7).asSequence().toList())
    println(mapOf("k" to 1).asSequence().map { it.key + it.value }.toList())
    println((1..5).asSequence().toList())
    println((1 until 4).asSequence().toList())
    println((1L..3L).asSequence().map { it * 10L }.toList())
    val n = 3
    println((0 until n).asSequence().map { it + 1 }.toList())
    println(generateSequence(1) { it * 2 }.take(6).toList())
    println(generateSequence(10) { if (it > 7) it - 3 else null }.toList())
    var counter = 0
    println(generateSequence { if (counter < 3) counter++ else null }.toList())

    // lazy operators
    val numbers = sequenceOf(1, 2, 3, 4, 5, 6, 7, 8)
    println(numbers.map { it * it }.toList())
    println(numbers.filter { it % 2 == 0 }.toList())
    println(numbers.filterNot { it % 2 == 0 }.toList())
    println(numbers.take(3).toList())
    println(numbers.drop(5).toList())
    println(numbers.takeWhile { it < 4 }.toList())
    println(numbers.dropWhile { it < 6 }.toList())
    println(numbers.mapIndexed { i, x -> i * x }.toList())
    println(numbers.mapNotNull { if (it % 3 == 0) it * 100 else null }.toList())
    println(sequenceOf(1, null, 2, null).filterNotNull().toList())
    println(sequenceOf(3, 1, 3, 2, 1).distinct().toList())
    println(sequenceOf("x", "y", "x").distinct().toList())
    println(sequenceOf(3, 1, 2).sorted().toList())
    println(sequenceOf(3, 1, 2).sortedDescending().toList())
    println(sequenceOf("bb", "a", "ccc").sortedBy { it.length }.toList())
    println(sequenceOf(1, 2, 3).flatMap { x -> sequenceOf(x, x * 10) }.toList())
    println(sequenceOf(sequenceOf(1, 2), sequenceOf(3)).flatten().toList())
    println(sequenceOf(1, 2, 3).zip(sequenceOf("a", "b")).toList())
    println(sequenceOf(1, 2, 3).zip(sequenceOf(10, 20, 30)) { a, b -> a + b }.toList())
    println(numbers.chunked(3).toList())
    println(double(numbers.take(3)).toList())
    println(numbers.filter { it > 2 }.map { it - 2 }.take(2).toList())

    // for loops over sequences
    for (x in numbers.take(3)) print("$x ")
    println()
    for ((i, x) in sequenceOf("a", "b", "c").withIndex()) print("$i=$x ")
    println()
    for (p in sequenceOf(Point(1, 2), Point(3, 4))) print("${p.x + p.y} ")
    println()
}
