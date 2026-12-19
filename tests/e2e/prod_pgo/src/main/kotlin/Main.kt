// P-379 phase 2: hot interface calls, the kind of call that a PGO profile lets Go devirtualise and inline
interface Shape {
    fun area(): Long
}

class Square(val side: Long) : Shape {
    override fun area(): Long = side * side
}

class Rectangle(val width: Long, val height: Long) : Shape {
    override fun area(): Long = width * height
}

fun total(shapes: List<Shape>, rounds: Int): Long {
    var sum = 0L
    for (round in 0 until rounds) {
        for (shape in shapes) sum += shape.area()
    }
    return sum
}

fun main() {
    println("total=" + total(listOf(Square(3), Rectangle(2, 5)), 1000))
}
