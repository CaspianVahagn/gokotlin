package app

import lib.Animal
import lib.Box
import lib.Color
import lib.Counter
import lib.Point
import lib.Registry
import lib.Shape
import lib.Square
import lib.data
import lib.exclaim
import lib.firstFuncs
import lib.funcsOf
import lib.greet
import lib.handlerOf
import lib.numbers
import lib.parse
import lib.show
import lib.shout
import lib.table
import lib.twice

class Dog : Animal(4) {
    override fun sound() = "woof"
}

fun area(s: Shape) = when (s) {
    is Square -> s.area()
    else -> -1
}

fun main() {
    println(greet("world"))
    println(shout("you"))
    println(show(1) + " " + show("a"))
    println(data().n)
    println(twice { 2 })
    println(numbers())
    println(table)
    val c = Counter(1)
    c.inc()
    println("${c.count} ${c.doubled}")
    println(parse("12"))
    println(area(Square(3)))
    val d = Dog()
    println("${d.sound()} ${d.title} ${d.describe()} ${d.short()} ${d.legs}")
    println("${Color.GREEN.warm()} ${Color.RED.rgb}")
    println(Point(1, 2).copy(y = 5))
    Registry.add("x")
    println(Registry.size)
    println(Box.of(2).map { it + 1 }.item.toString() + Box.KIND)
    println("hi".exclaim())
    println(handlerOf()("h"))
    println("${funcsOf()["up"]}${firstFuncs.size}")
}
