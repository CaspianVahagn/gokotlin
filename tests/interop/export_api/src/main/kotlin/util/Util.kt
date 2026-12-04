package util

import geom.Animal
import geom.Counter

// a second Kotlin package: `internal` of geom is called from here, so it is exported with a mark (ADR-0030 #2)

class Dog(name: String) : Animal(name) {
    override fun sound(): String = "woof"
}

fun resetAll(c: Counter): Int {
    c.reset()
    return c.count
}
