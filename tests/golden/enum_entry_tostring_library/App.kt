package app

import lib.*

fun main() {
    println("${E.A} ${E.B} ${E.entries}")
    println(E.A.name + E.B.name)
    println(E.valueOf("A").name.length)
    println(E.entries.map { it.name })
    println(E.A.toString().length)
}
