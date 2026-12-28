package app

import lib.Shape
import lib.Sq
import lib.largest
import lib.ownTotal
import lib.shapes
import lib.squares
import lib.total

class Circle(val r: Int) : Shape { override fun area(): Int = 3 * r * r }

fun main() {
    println(total(arrayOf(Circle(1)))); println(total(arrayOf(Sq(1), Circle(2)))); println(total(shapes))
    println(ownTotal()); println(largest(squares)); println(largest(arrayOf(Circle(4))))
    val mine: Array<out Shape> = squares
    for (x in mine) println(x.area())
    println(shapes.size + mine.size)
}
