package app

import base.Counter
import base.Mid
import base.Plain
import base.Quiet
import base.Box
import base.Square
import base.Triangle
import remote.Remote
import remote.RemoteMid

fun main() {
    val a = Counter(1)
    val r = Remote(5)
    println(a.sum(r))
    a.take(r)
    println(a.describe())
    println(r.describe())
    r.bump()
    a.absorb(r)
    println(a.describe())
    println(r.describe())
    println(a.table(r))
    println(a.orMinus(r))
    println(a.orMinus(null))
    println(a.ofAny(r))
    println(a.ofAny("x"))
    println(Counter.generic(r))
    println(Counter.generic(Plain(7)))
    val f = a.later(r)
    r.bump()
    println(f())
    val m = RemoteMid(3)
    println(a.ofMid(m))
    println(a.ofMid(Mid(4)))
    println(Counter.peek(m))
    println(Counter.Inspector().look(r))
    println(m.describe())
    println(Quiet().twice())
    boxes()
}

fun boxes() {
    val a = Box("a")
    val b = Box("b")
    a.swap(b)
    println(a.get() + b.get())
    println(Square().more(Triangle()))
    println(Triangle().more(Square()))
}
