package app

import lib.Holder
import lib.Named
import lib.Shape
import lib.Yes
import lib.equal
import lib.equalLists
import lib.has
import lib.hidden
import lib.none
import lib.same

class Mine { override fun equals(other: Any?): Boolean { println("Mine equals $other"); return true }; override fun hashCode() = 2 }

fun main() {
    // the class of the library in the code of the program
    val y: Yes? = Yes(1)
    val n: Yes? = null
    println("1 ${y == n} ${n == y} ${y == null}")
    println("2 ${same(y, null)} ${same<Any?>(Yes(2), null)}")
    println("3 ${listOf(y) == listOf(n)} ${listOf(n).contains(y)} ${listOf(y).indexOf(n)}")
    val s: Shape = Yes(3)
    val sn: Shape? = null
    println("4 ${s == sn} ${same(s, null)}")
    println("5 ${hidden() == none()} ${same<Named?>(hidden(), null)} ${listOf<Named?>(hidden()) == listOf(none())}")
    println("6 ${mapOf(1 to y) == mapOf(2 to n)}")
    // the class of the program, and that of the library, in the code of the library
    println("7 ${equal(Mine(), null)} ${equal(null, Mine())} ${equal(y, null)} ${equal(1, null)}")
    println("8 ${has<Any?>(listOf(null), Mine())} ${has(listOf(Mine()), null)} ${has(listOf(null), y)}")
    println("9 ${equalLists(listOf<Mine?>(Mine()), listOf(null))} ${Holder(Mine()).holds(null)} ${Holder<Mine>(null).holds(Mine())}")
}
