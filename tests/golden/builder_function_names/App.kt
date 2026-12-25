// P-544 (ADR-0065): a builder beside a class of its name is `BuildX`, beside a property of its class `WithX`, in either order of files and declarations, in a
// library header and across a hierarchy; no warning. Where that is taken too, the old `_2` with the warning
package app

import gokotlin.GoName
import lib.*

fun world(block: World.() -> Unit): World = World().apply(block) // the class is in another file

class World {
    var size = 0
}

private class Secret {
    var code = 0
}

private fun secret(block: Secret.() -> Unit): Secret = Secret().apply(block)

class Taken
fun buildTaken() = 1
fun taken(block: Taken.() -> Unit): Taken = Taken().apply(block) // `BuildTaken` is taken: `Taken_2` and a warning

class Shape(val sides: Int)
fun shape(block: () -> Int): Shape = Shape(block()) // overloads are told apart by their parameters already
fun shape(extra: Int, block: () -> Int): Shape = Shape(extra + block())

class Named
@GoName("MakeNamed")
fun named(block: () -> Unit): Named { block(); return Named() }

// no builder (the last parameter is no function): `_2` and the warning, as before
class Plain
fun plain(n: Int): Int = n

private class Hidden
fun hidden(block: () -> Unit) = block() // `Hidden`, the class is `hidden`: no clash

fun main() {
    println(world { size = 3 }.size)
    println(secret { code = 4 }.code)
    taken { }
    println(buildTaken())
    println(shape { 3 }.sides)
    println(shape(1) { 3 }.sides)
    named { println("named") }
    println(plain(5))
    hidden { println("hidden") }
    val s = scene {
        add("a")
        group("g") { add("b") }
    }
    println(s.items)
    val t = Tank()
    t.cannon(2) { println("fire ${t.cannon}") }
    val guns: List<Gun> = listOf(Rifle(), Mortar())
    for (g in guns) g.barrel { println(g.barrel) }
    Sniper().barrel { println("sniper") }
}
