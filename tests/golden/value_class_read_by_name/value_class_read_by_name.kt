// P-514: `( )` reads the properties of a value class by name since Kotlin 2.5; a warning where a name stands at another position than its property
value class Point(val x: Int, val y: Int) {
    operator fun component1() = x
    operator fun component2() = y
}

value class Span(val start: Int, val stop: Int) {
    val size get() = stop - start
}

fun main() {
    val (y, x) = Point(1, 2) // warning, both ways out
    println("$y $x")
    for ((y, x) in listOf(Point(3, 4))) println("$y $x") // warning
    listOf(Point(5, 6)).forEach { (y) -> println(y) } // warning
    var (stop, start) = Span(7, 9) // warning, no componentN: only by name
    stop++
    println("$stop $start")
    val (size, stop2) = Span(1, 4).let { it.size to it.stop } // a Pair: by position
    println("$size $stop2")

    // silent: the order of the class, a name that is no constructor property, the forms that say what is meant
    run { val (x, y) = Point(1, 2); println("$x $y") }
    run { val (size) = Span(1, 4); println(size) }
    run { (val y, val x) = Point(1, 2); println("$y $x") }
    run { val [y, x] = Point(1, 2); println("$y $x") }
    for ((val y, val x) in listOf(Point(3, 4))) println("$y $x")
    listOf(Point(5, 6)).forEach { [y] -> println(y) }
    @Suppress("VALUE_CLASS_READ_BY_NAME")
    run { val (y, x) = Point(1, 2); println("$y $x") }
}
