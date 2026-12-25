package app

import lib.Box
import lib.P
import lib.distinct
import lib.map
import lib.maybe
import lib.of

fun <T> firstOf(p: P<List<T>>): P<T> = map(p) { it.first() }

fun main() {
    println(of(listOf("a", "b")).next())
    println(maybe<Int?>(3).next())
    println(maybe<String?>(null).next())
    println(Box(1).pair("x").next())
    println(map(of(listOf(1, 2))) { it * 10 }.next())
    println(firstOf(of(listOf(listOf("f"), listOf("g")))).next())
    val add = distinct<String>().next()
    println("${add("a")} ${add("a")}")
}
