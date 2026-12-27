package app

import lib.*

fun take(x: Named) {
    println("take")
    println(x.name)
}

fun two(a: Int, x: Named, b: Int) = println("$a ${x.name} $b")

fun n(i: Int): Int {
    println("n$i")
    return i
}

fun main() {
    take(L)
    take(L)
    println(L.hello())
    take(Inert)
    Plain
    println(Plain.SIZE)
    two(n(1), Level, n(2))
    val s: Named = Source
    println("a value")
    println(s.name)
    val inner: () -> Named = { Outer.Inner }
    println("a lambda")
    take(inner())
    spliced { println(it.name) }
    take(own())
    println(listOf(L, Taken).map { it.name })
    startTakenCompanion()
    for (i in 1..2) {
        try {
            take(Broken)
        } catch (e: Throwable) {
            println("caught $i")
        }
    }
}
