package app

// the program file sorts before Lib.kt: its calls are lowered before the defaults of lib are (the helpers must not depend on that order)

import lib.Base
import lib.Box
import lib.Config
import lib.Counter
import lib.Registry
import lib.Shape
import lib.Unit2
import lib.banner
import lib.greet
import lib.joined
import lib.localUse
import lib.Holder
import lib.Point
import lib.Pool
import lib.choose
import lib.emptyOr
import lib.fromMore
import lib.greetDefaultGreeting
import lib.greetTwice
import lib.handler
import lib.order
import lib.pick
import lib.produce
import lib.shout
import lib.size
import util.px

class Triangle : Shape()

class Derived : Base()

class IntHolder : Holder<Int>(1)

fun apply(f: (String) -> String) = f("ref")

fun trace(s: String): String { println("arg $s"); return s }

fun main() {
    println(greet("world"))
    println(greet("you", "hi"))
    println(banner("title"))
    println(banner("t", 3))
    println(order(trace("a"), c = trace("c")))
    println(joined("x", "y"))
    println("go".shout())
    println(produce())
    println(Counter(5).next())
    println(Config("srv").port)
    println(Registry.key(7))
    println(Unit2.of())
    println(Triangle().sides)
    val d: Base = Derived()
    println(d.label())
    println(Box(listOf("a", "b", "c")).take())
    println(pick(listOf(1, 2, 3)))
    println(localUse())
    println(size(3))
    println(px(4))
    println(fromMore())
    println(greetDefaultGreeting())
    println(greetTwice("twice"))
    println(Pool("seed").get())
    println(emptyOr<Int>())
    println(IntHolder().size() + Holder("x").size())
    println(Point(1, 2).copy(x = 5).sum())
    println(choose(11) + " " + choose(1))
    println(handler())
    println(apply(::greet))
}
