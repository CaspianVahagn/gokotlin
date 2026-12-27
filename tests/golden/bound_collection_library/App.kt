package app

import lib.*

fun main() {
    val sq = listOf(Sq(1), Sq(2))
    println(areas(sq))
    println(keep(sq)[1].s)
    println(mutableListOf(1, 2).logged().removeLast())
    println(Box(listOf(1, 2)).total())
    println(listOf(1, 2).half)
}
