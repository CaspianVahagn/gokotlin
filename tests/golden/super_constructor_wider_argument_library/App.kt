package app

import lib.Cell
import lib.Shape
import lib.Sq
import lib.Two

class AnyCell(k: String) : Cell<Any>(k)
class ShapeCell(s: Sq) : Cell<Shape>(s)
class IntCell(n: Int) : Cell<Int>(n)
class IntAny(n: Int, k: String) : Two<Int, Any>(n, k)

fun main() {
    println("${AnyCell("a").v} ${ShapeCell(Sq(2)).v.area()} ${IntCell(3).v}")
    println("${IntAny(1, "b").a + 1} ${IntAny(1, "b").b} ${IntAny(1, "b").n}")
    println(object : Cell<Any>(Sq(3).area()) {}.v)
}
