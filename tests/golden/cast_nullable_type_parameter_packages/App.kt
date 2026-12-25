package app

import go.time.Time
import go.time.unix
import lib.Slot
import lib.cast
import lib.isOf
import lib.largest
import lib.source

@JvmInline
value class Id(val n: Int)

data class Point(val x: Int)

fun main() {
    println("${Slot<String?>("c").next()} ${Slot<Int?>(3).next()} ${Slot<Id?>(Id(4)).next()} ${Slot<Point?>(Point(5)).next()} ${Slot<Int?>(null).next()}")
    println("${Slot<String?>("c").safe()} ${Slot<Int?>("no").safe()}")
    println("${cast<String?>("s")} ${cast<String?>(null)} ${cast<List<Int>>(mutableListOf(1, 2))} ${source<Int?>(7).next()}")
    val any: Any = "a"
    println("${isOf<String?>(any)} ${isOf<Int?>(any)} ${isOf<Int?>(null)}")
    println("${largest(listOf(2, 5, 3))} ${largest(listOf("b", "a"))} ${largest(listOf<Int>())}")
    val t: Any = unix(5, 0)
    println("${cast<Time>(t).unix()} ${cast<Time?>(t)?.unix()} ${cast<Time?>(null)?.unix()}")
}
