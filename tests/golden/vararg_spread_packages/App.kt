package app

import lib.*

class Mine : Sink { override fun put(vararg xs: Int): Int { xs[2] = 70; return xs[2] } }
class Sub : First()

fun main() {
    val a = intArrayOf(1, 2, 3)
    val sinks: List<Sink> = listOf(First(), hidden(), Mine(), Sub(), Through(Mine()))
    for (s in sinks) println("${s.put(*a)} ${onto(s, a)} ${a.toList()}")
    println("${Sub().put(*a)} ${Mine().put(*a)} ${Through(First()).put(*a)} ${a.toList()}")
    val k = Kept(*a)
    println("${wipe(*a)} ${size(*a)} ${Reads().total(*a)} ${a.toList()}")
    a[0] = 9
    println(k.xs.toList())
    val s = arrayOf("x", "y")
    println(Row(*s, sep = "-").text)
}
