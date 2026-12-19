package app

import lib.Label
import lib.Shelf
import lib.chained
import lib.firstOr
import lib.isString
import lib.lastOf
import lib.local
import lib.order
import lib.paren
import lib.tagTwice
import lib.tagged
import lib.twice

fun trace(s: String): String { println("arg $s"); return s }

fun main() {
    val s = "shadow"
    println(tagged("a"))
    println(tagged(s))
    println(chained("b"))
    println(twice(1))
    println(firstOr(listOf(3, 12, 40)) + firstOr(listOf()))
    println(order(trace("a"), c = trace("c")))
    println(Shelf(3).describe())
    println(Label("t").shown)
    println(lastOf(listOf("x", "y")))
    println(isString("s").toString() + " " + isString(1))
    println(paren("p"))
    println(local())
    println(tagTwice("z"))
}
