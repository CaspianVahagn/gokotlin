package app

import lib.Box
import lib.K
import lib.Op
import lib.P
import lib.ext
import lib.lst
import lib.opt
import lib.plain
import lib.run1

class Mine : Op(7) { override fun name(): String = "mine" }
fun <E> through(e: E): E = run1(e)

fun main() {
    println("${run1(1)} ${run1("s")} ${run1<Int?>(null)} ${through(2.5)}"); println("${plain(1)} ${plain(1, 5)} ${plain(1, p = object : P<Int> { override fun next(): Int = -1 })}")
    println("${Box("a", 3).get()} ${Box(1, 3).get(9)} ${K("k").p.next()} ${K(4).p.next()}")
    val m = Mine(); println("${m.f()} ${m.f()} ${Op(2).f()} ${"four".ext()} ${lst(listOf(1, 2))} ${opt(3)} ${opt(null)}")
}
