package app

import lib.Box

fun main() {
    val b: Box<*> = Box(listOf(1))
    println(b.take())
}
