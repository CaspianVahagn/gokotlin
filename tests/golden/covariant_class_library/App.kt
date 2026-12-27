package app

import lib.Box
import lib.Err
import lib.Item
import lib.Ok
import lib.Res
import lib.Shape
import lib.Special
import lib.Sq
import lib.boxed
import lib.load
import lib.show
import lib.take
import lib.wrap

class Circle(val r: Int) : Shape { override fun area(): Int = 3 * r * r }
fun local(n: Int): Res<Shape> = if (n > 0) Ok(Circle(n)) else Err("local")
fun name(i: Item<Any>): String = "${i.label()} ${i.v}"

fun main() {
    println(take(Box(Circle(1)))); println(take(wrap(Sq(2)))); println(take(boxed(3)))
    for (n in 0..1) println("${show(local(n))} ${show(load(n))}")
    println(name(Item(1))); println(name(Special("s")))
    val r: Res<Any> = Ok(5); println(if (r is Ok) r.v else "none")
}
