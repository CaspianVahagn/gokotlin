// P-514: since Kotlin 2.5 `val (b, a) = v` of a value class with several properties reads the properties of these names, not `component1()` and `component2()`.
// `[x, y]` is the form by position. A data class, a `Pair` and a map entry are still read by position with `( )`.
value class Point(val a: Int, val b: Int) {
    operator fun component1() = a
    operator fun component2() = b
}

data class Row(val a: Int, val b: Int)

fun main() {
    val (b, a) = Point(1, 2)
    println("$b $a")
    for ((b, a) in listOf(Point(3, 4))) println("$b $a")
    listOf(Point(5, 6)).forEach { (b, a) -> println("$b $a") }
    val [x, y] = Point(7, 8)
    println("$x $y")
    listOf(Point(9, 10)).forEach { [x, y] -> println("$x $y") }
    val (second, first) = Row(11, 12)
    println("$second $first")
    val (right, left) = 13 to 14
    println("$right $left")
}
