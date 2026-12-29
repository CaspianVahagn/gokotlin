package app

import lib.*

internal inline fun checked(f: () -> Unit) = check { f() }

fun main() {
    val b: Box<*> = Box("s")
    b.use { println(it) }
    check { println("f") }
    checked { println("g") }
    Checks().check { }
}
