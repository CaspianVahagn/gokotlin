package app

import app.util.twice
import lib.Animal
import lib.Box
import lib.Check
import lib.Click
import lib.Color
import lib.Config
import lib.Counter
import lib.Event
import lib.Greeter
import lib.Key
import lib.Point
import lib.Quit
import lib.Registry
import lib.Shape
import lib.countIf
import lib.describeBox
import lib.describeBoxes
import lib.double
import lib.extra.Tag
import lib.extra.firstOr
import lib.extra.origin
import lib.item
import lib.label
import lib.parse
import lib.render
import lib.shout
import lib.sum

class Square : Shape("square") {
    override fun sides() = 4
    override fun describe() = "big " + super.describe()
}

class Dog : Animal() {
    override val legs = 4
}

class Friend(override val who: String) : Greeter

fun boxKind(x: Any): String = if (x is Box<*>) firstOf(listOf(x)) else "not a box"

fun firstOf(boxes: List<Box<*>>): String = "box " + boxes.first().item

fun kind(e: Event) = when (e) {
    is Click -> "click ${e.x}"
    Quit -> "quit"
    is Key -> "key ${e.code}"
}


fun main() {
    val c = Counter(1)
    c.inc()
    c.inc(2)
    println(c.count)
    println(Square().describe() + " " + Square().area())
    println(listOf(Click(1, 2), Quit, Key('k')).map { kind(it) })
    val seen = mutableMapOf<Point, String>()
    seen[Point(1, 2)] = "a"
    println("${seen[Point(1, 2)]} ${seen.containsKey(origin())}")
    val tags = setOf(Tag("a"), Tag("a"), Tag("b"))
    println(tags.size)
    // a star projection of a library class: the library's own, and the program's (P-391): its erased interface `lib.BoxAny` from the header's `erased=BoxAny`
    println(describeBoxes())
    println(boxKind(Box(2.5)) + " " + boxKind("no") + " " + describeBox(Box('c')))
    val f = ::double
    println(f(21) + twice(1))
    println(label("x") + " " + label("y", "!"))
    println(render(1) + render("a") + render(Point(0, 0)))
    println(item(7).id)
    println("hey".shout)
    Registry.add("x")
    println(Registry.size)
    println(Config.create().level + Config.DEFAULT)
    println(Config.made)
    println(Color.GREEN.warm().toString() + Color.entries.map { it.rgb })
    println(countIf(listOf(1, 2, 3, 4)) { it % 2 == 0 })
    println(Friend("bob").greet())
    try {
        parse("q")
    } catch (e: IllegalArgumentException) {
        println(e.message)
    }
    val arr = intArrayOf(4, 5)
    println(sum(1, 2, 3) + sum(*arr))
    println(Dog().walk())
    println(firstOr(emptyList(), "none"))
}
