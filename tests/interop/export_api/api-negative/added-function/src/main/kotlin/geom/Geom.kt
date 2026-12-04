package geom

// P-43: a small library whose exported Go surface is pinned by api.txt (gokt api-check)

interface Shape {
    val label: String
    fun area(): Double
}

class Circle(val radius: Double) : Shape {
    override val label: String = "circle"
    override fun area(): Double = 3.0 * radius * radius
    fun grow(by: Double): Circle = Circle(radius + by)
}

data class Point(val x: Int, val y: Int)

enum class Color { RED, GREEN }

open class Animal(val name: String) {
    open fun sound(): String = "..."
}

class Counter {
    var count: Int = 0
    fun inc(): Int { count++; return count }
    internal fun reset() { count = 0 }
}

// a property of a final class is a field `Level`; with an accessor body it would be the method `Level()` (the api-negative variant `field-to-method`)
class Gauge {
    val level = 1
}

const val MAX_SIDES: Int = 12

fun distance(a: Point, b: Point): Double { val d = (a.x - b.x) + (a.y - b.y); return (if (d < 0) -d else d).toDouble() }

fun <T> firstOr(xs: List<T>, default: T): T = if (xs.isEmpty()) default else xs[0]

fun pair(a: Int, b: String): Pair<Int, String> = Pair(a, b)

internal fun secret(): Int = 7

fun perimeter(c: Circle): Double = 6.0 * c.radius
