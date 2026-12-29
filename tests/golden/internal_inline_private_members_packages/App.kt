package app

import lib.*

class Sub : Base(10) { override fun shown() = 80 }

fun main() {
    Counter.create { a -> Counter.create { b -> a.run(b) { println("counter $it") }; println(b.name) }; println(a.shown) }
    Registry.put("a") { 3 }
    Node(1, "x").all(Node(2, null)) { println("node $it") }
    Node("k", 1).all(Node("a", null)) { println("node $it") }
    Base(1).open { println("base $it") }
    val sub = Sub()
    sub.open { println("sub $it") }
    val base: Base = sub
    base.open { println("base $it") }
    Point(1, "d").parts { x, y -> println("$x $y") }
    Level.HIGH.codes { println("level $it") }
    Id.of("i") { id -> id.show { println(it) } }
    val door: Any = Door()
    println(door is Closer)
    (door as Door).shut { println("shut") }
}
