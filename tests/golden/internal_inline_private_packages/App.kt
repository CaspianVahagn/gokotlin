package app

import kotlinx.coroutines.runBlocking
import lib.*
import mid.*

fun main() {
    println(first)
    v { println("x") }
    count { println("count $it") }
    lists { println("list $it") }
    properties { println(it) }
    println(seen)
    greets { println(it) }
    generics(1, 2) { println(it) }
    generics("b", "a") { println(it) }
    values { println(it) }
    runBlocking { slowly { println("slow $it") } }
    guards { println("guarded") }
    println(counterForInline())
    outer { println("outer $it") }
    println(sum())
    local()
    println(listOf(1, 2).map { i -> var r = 0; count { r += it * i }; r })
}
