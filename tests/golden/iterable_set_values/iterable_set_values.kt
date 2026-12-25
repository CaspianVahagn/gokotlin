// P-497: a set as a value of the type `Iterable` (`rt.SetIterable`), and the inline functions of the program over an `Iterable`, which walk what they are given
data class Point(val x: Int, val y: Int)

interface Shape {
    fun area(): Int
}

class Square(val side: Int) : Shape {
    override fun area() = side * side
}

class Box(val xs: Iterable<Int>)

fun total(xs: Iterable<Int>): Int {
    var sum = 0
    for (x in xs) sum += x
    return sum
}

fun <T> firstOf(xs: Iterable<T>): T = xs.first()

fun keep(xs: Iterable<Int>): Iterable<Int> = xs

fun area(shapes: Iterable<Shape>) = shapes.sumOf { it.area() }

fun nullable(s: Set<Int>?): Iterable<Int>? = s

fun source(f: () -> Set<Int>): () -> Iterable<Int> = f

inline fun <T> Iterable<T>.twice(f: (T) -> Unit) {
    for (x in this) f(x)
    for (x in this) f(x)
}

inline fun <T> matches(xs: Iterable<T>, f: (T) -> Boolean): Int {
    var n = 0
    xs.forEach { if (f(it)) n++ }
    return n
}

fun main() {
    println(total(setOf(1, 2, 3)))
    println(total(mapOf(1 to 2, 3 to 4).keys))
    println(firstOf(setOf(Point(5, 6))))
    println(firstOf(setOf(listOf(1.5))))
    println(keep(setOf(7)).joinToString())
    println(keep(setOf(7)))
    println(Box(setOf(8)).xs.first())
    println(area(setOf(Square(1), Square(2))))
    println("${nullable(null)?.first()} ${nullable(setOf(3))?.first()}")
    println(source { setOf(1, 2) }().count())
    val all: Iterable<Any> = setOf(1)
    println(all.first())
    val it = setOf(9).iterator()
    while (it.hasNext()) println(it.next())

    var n = 0
    setOf(1, 2).twice { n += it }
    (1..3).twice { n += it }
    mapOf("a" to 4).values.twice { n += it }
    println(n)
    println("${matches(setOf(1, 2, 3)) { it > 1 }} ${matches(1..9 step 2) { it > 3 }} ${matches(listOf("a", "b")) { it == "a" }}")
}
