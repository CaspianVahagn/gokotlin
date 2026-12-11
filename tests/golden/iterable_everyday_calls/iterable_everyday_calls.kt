// P-214: the everyday calls on an `Iterable` receiver (`sumOf`, `count`, `any`, `none`, `all`, `first`, `forEach`, `map`, `filter`, `toList`, `joinToString`):
// inline loops over the receiver, so an `Iterable` parameter, a class of the program, a WidenIterable view, `Map.values` (a `Collection`) and a range work,
// a `List` or a `Set` keeps its own overload. Early exits stop asking the iterator; every call asks the receiver for a new iterator.
interface Shape {
    fun area(): Int
}

class Sq(val side: Int) : Shape {
    override fun area(): Int = side * side
    override fun toString(): String = "Sq($side)"
}

/** Counts the elements it hands out, so a test sees where an early exit stopped. */
class Counted(private val items: List<Int>) : Iterable<Int> {
    var handedOut = 0
    override fun iterator(): Iterator<Int> = object : Iterator<Int> {
        var at = 0
        override fun hasNext(): Boolean = at < items.size
        override fun next(): Int {
            handedOut++
            return items[at++]
        }
    }
}

class Countdown(private val from: Int) : Iterable<Int> {
    override fun iterator(): Iterator<Int> = object : Iterator<Int> {
        var n = from
        override fun hasNext(): Boolean = n > 0
        override fun next(): Int = n--
    }
}

fun totalArea(shapes: Iterable<Shape>): Int = shapes.sumOf { it.area() }
fun <T> describe(xs: Iterable<T>): String = "${xs.count()} item(s): " + xs.joinToString(" | ", "{", "}")
fun <T> firstOf(xs: Iterable<T>): T = xs.first()
fun widen(xs: Iterable<Sq>): Iterable<Shape> = xs

fun firstNegative(xs: Iterable<Int>): Int {
    xs.forEach { if (it < 0) return it }
    return 0
}

fun main() {
    val shapes: Iterable<Shape> = listOf(Sq(1), Sq(2), Sq(3))
    println(totalArea(shapes))
    println(shapes.sumOf { it.area().toLong() * 1_000_000_000L })
    println(shapes.sumOf { it.area() / 2.0 })
    println(shapes.count())
    println(shapes.count { it.area() > 1 })
    println(shapes.any())
    println(shapes.any { it.area() == 4 })
    println(shapes.none())
    println(shapes.none { it.area() > 100 })
    println(shapes.all { it.area() > 0 })
    println(shapes.first())
    println(shapes.first { it.area() > 3 })
    println(shapes.map { it.area() })
    println(shapes.filter { it.area() % 2 == 1 })
    println(shapes.toList())
    println(shapes.joinToString())
    println(shapes.joinToString(separator = "; ", prefix = "<", postfix = ">") { "a=" + it.area() })
    shapes.forEach { print("${it.area()} ") }
    println()
    println(shapes.filter { it.area() > 1 }.map { it.area() }.sumOf { it })

    // a class of the program: each call asks for a new iterator, early exits stop asking
    val c = Counted(listOf(5, -1, 7, -2))
    println(c.any { it < 0 })
    println(c.handedOut)
    c.handedOut = 0
    println(c.first { it > 5 })
    println(c.handedOut)
    c.handedOut = 0
    println(c.all { it > 0 })
    println(c.handedOut)
    c.handedOut = 0
    println(c.none { it == 7 })
    println(c.handedOut)
    c.handedOut = 0
    println(c.any())
    println(c.handedOut)
    println(c.sumOf { it })
    println(firstNegative(c))
    println(describe(c))
    println(describe(Countdown(3)))
    println(firstOf(Countdown(4)))
    println(widen(listOf(Sq(2))).sumOf { it.area() })
    println(totalArea(widen(listOf(Sq(2), Sq(4)))))

    // empty receivers
    val nothing = Countdown(0)
    println(nothing.count())
    println(nothing.any())
    println(nothing.none())
    println(nothing.all { false })
    println(nothing.sumOf { it })
    println(nothing.toList())
    println(nothing.map { it })
    println(nothing.joinToString(prefix = "[", postfix = "]"))
    println(describe(nothing))
    try {
        nothing.first()
    } catch (e: NoSuchElementException) {
        println(e.message)
    }
    try {
        Countdown(2).first { it > 5 }
    } catch (e: NoSuchElementException) {
        println(e.message)
    }

    // elements: nullable, Double, Char
    val maybes: Iterable<Int?> = listOf(1, null, 3)
    println(maybes.joinToString())
    println(maybes.count { it == null })
    val doubles: Iterable<Double> = listOf(1.5, 2.0)
    println(doubles.joinToString("/"))
    println(doubles.sumOf { it })
    println(('a'..'d').joinToString(""))

    // a nullable receiver through a safe call
    var maybeShapes: Iterable<Shape>? = shapes
    println(maybeShapes?.sumOf { it.area() })
    maybeShapes = null
    println(maybeShapes?.sumOf { it.area() })

    // Map.values is a Collection (a Go slice); the order of a Go map is random (D14), so only order-free results here
    val ages = mapOf("ann" to 31, "bob" to 25, "cy" to 40)
    println(ages.values.sumOf { it })
    println(ages.values.count { it > 30 })
    println(ages.values.any { it < 26 })
    println(ages.values.all { it > 20 })
    println(ages.values.map { it + 1 }.sorted())
    println(ages.values.filter { it > 30 }.sorted())

    // a range is an Iterable too
    println((1..4).sumOf { it * it })
    println((1..10 step 3).count())
    println((1..5).any { it == 3 })
    println((5 downTo 1).first())
    println((1 until 4).joinToString("+"))

    // a List or a Set keeps its own overload
    println(listOf(1, 2, 3).sumOf { it })
    println(setOf(4, 5).count())
}
