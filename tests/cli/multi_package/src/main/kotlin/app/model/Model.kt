package app.model

import app.util.Box
import app.util.usesSecret

interface Shape {
    val area: Double
}

class Circle(val r: Double) : Shape {
    override val area: Double get() = 3.0 * r * r
}

class Square(val side: Double) : Shape {
    override val area: Double get() = side * side
}

fun describe(s: Shape): String = when (s) {
    is Circle -> "circle r=" + s.r + " area=" + s.area
    is Square -> "square side=" + s.side + " area=" + s.area
    else -> "shape " + Box(usesSecret()).value
}

fun total(shapes: List<Shape>): Double {
    var sum = 0.0
    for (s in shapes) sum += s.area
    return sum
}
