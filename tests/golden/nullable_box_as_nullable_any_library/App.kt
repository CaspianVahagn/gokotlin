package app

import go.time.Duration
import lib.Cell
import lib.Shape
import lib.pick
import lib.show

value class Rect(val a: Int, val b: Int) : Shape { override fun area(): Int = a * b }
class AnyCell(k: String?) : Cell<Any>(k)
class RectCell(r: Rect?) : Cell<Shape>(r)

fun probe(k: String?, r: Rect?, d: Duration?) {
    println("${AnyCell(k).v} ${AnyCell(k).v == null} ${RectCell(r).v?.area()} ${RectCell(r).v == null}")
    println("${pick<Any>(k, 1)} ${show<Any>(k)} ${show<Any>(r)} ${show<Any>(d)} ${pick<Shape>(r, Rect(1, 1)).area()}")
    val c = Cell<Any>(d)
    println("${c.v} ${c.v == null}")
    c.set(r); println("${c.v} ${c.v == null} ${c.v is Rect}")
    c.v = k; println("${c.v} ${c.v == null}")
}

fun main() {
    probe("k", Rect(2, 3), Duration(1500000000L))
    probe(null, null, null)
}
