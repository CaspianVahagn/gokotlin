package shapes

// P-44: the Kotlin library whose exported tree is committed in ../consumer/lib and used by a pure Go module (no JDK)

class NegativeSize(message: String) : Exception(message)

interface Shape {
    val name: String
    fun area(): Double
}

class Rect(val width: Double, val height: Double) : Shape {
    override val name: String = "rect"
    override fun area(): Double = width * height
}

class Square(side: Double) : Shape {
    override val name: String = "square"
    private val side = side
    override fun area(): Double = side * side
}

enum class Unit { CM, INCH }

fun total(shapes: List<Shape>): Double {
    var sum = 0.0
    for (s in shapes) sum += s.area()
    return sum
}

fun largest(shapes: List<Shape>): Pair<String, Double> {
    var best = shapes[0]
    for (s in shapes) if (s.area() > best.area()) best = s
    return Pair(best.name, best.area())
}

@Throws(NegativeSize::class)
fun squareOf(side: Double): Square {
    if (side < 0.0) throw NegativeSize("side is negative: $side")
    return Square(side)
}

// an exception that escapes the library: the Go consumer sees a panic with Kotlin frames (//line) unless the tree was exported with --no-line
fun explode(reason: String): Int {
    check(reason.isEmpty()) { "exploded: $reason" }
    return 0
}
