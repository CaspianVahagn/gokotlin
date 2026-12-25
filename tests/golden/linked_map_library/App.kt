package app

import lib.Defaults
import lib.Point
import lib.Registry
import lib.Store
import lib.distinctOf
import lib.eachEntry
import lib.lastKey
import lib.merged

class Memory : Store {
    override fun load() = linkedMapOf(2 to linkedSetOf("y", "x"), 1 to linkedSetOf())
}

fun main() {
    val r = Registry("r").add("z", 1).add("a", 2)
    println("${r.name} ${r.entries} ${r.tags}")
    r.tags = linkedSetOf("q", "b")
    println(r.tags?.first())
    r.entries.eachEntry { k, v -> println("$k $v") }
    println(lastKey(r.entries))
    println(distinctOf(listOf(3, 1, 3)))
    println(merged(r.entries, linkedMapOf("m" to 3, "z" to 9)))
    println(Defaults.points)
    println(Defaults.points[Point(0, 0)])
    println(Defaults.points.keys.map { it.x })
    val store: Store = Memory()
    for ((k, v) in store.load()) println("$k $v")
}
