package app

import lib.P
import lib.each
import lib.gen
import lib.ints
import lib.isA
import lib.own

fun here(xs: List<Int>): List<P<String>> = xs.map { x -> object : P<String> { override fun next(): String = "<$x>" } }

fun main() {
    println(ints(3).map { it.next() }); println(gen(listOf("a", "b")).map { it.next() }); println(gen(listOf<Int?>(1, null)).map { it.next() }); println(own(4))
    var k = 2
    val e = each(listOf(1, 2)) { it * k }; k = 5
    println(e.map { it.next() }); println(each(listOf("x", "yy")) { it.length }.map { it.next() })
    println(isA<String>(listOf("a", 1)).map { it.next() }); println(isA<Int>(listOf("a", 1)).map { it.next() }); println(here(listOf(1, 2)).map { it.next() })
}
