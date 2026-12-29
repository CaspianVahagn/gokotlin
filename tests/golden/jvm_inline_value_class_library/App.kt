package app

import lib.*

fun main() {
    val [cm] = Meters(2)
    println(cm)
    for ((value) in listOf(Meters(3))) println(value)
    val (stop, start) = Span(1, 4) // warning
    println("$stop $start")
    listOf(Span(5, 6)).forEach { [a, b] -> println("$a $b") }
    println("${Id(1, 2) == Id(1, 3)} ${Id(1, 2).equals(Id(1, 3))}")
}
