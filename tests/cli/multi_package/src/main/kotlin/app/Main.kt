package app

import app.model.Circle
import app.model.Shape
import app.model.Square
import app.model.describe
import app.model.total
import app.util.Color
import app.util.Counter
import app.util.Box
import app.util.MAX_ITEMS
import app.util.shout
import app.util.visits

// the same name as a function of app.util: each package has its own scope
fun greet(name: String): String = "main says hi to " + name

class Local(val label: String)

fun main() {
    println(greet("gokt"))
    println(app.util.greet("util"))
    println("hello".shout())
    println(MAX_ITEMS)
    val box = Box(41)
    println(box.map { it + 1 }.value)
    Counter.inc()
    Counter.inc()
    println(Counter.count)
    visits = visits + 3
    println(visits)
    val shapes: List<Shape> = listOf(Circle(2.0), Square(3.0))
    for (s in shapes) println(describe(s))
    println(total(shapes))
    println(Color.GREEN.name + " " + Color.valueOf("BLUE").hex)
    println(Local("local").label)
}
