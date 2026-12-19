package app

import lib.Base
import lib.SHOWN
import lib.all
import lib.firstName
import lib.lookup

const val HIDDEN = 3

class Spy : Base() {
    private val secret = 2
    private fun helper() = 5
    override fun reveal() = super.reveal() + secret + helper()
}

fun main() {
    println(lookup(1) + SHOWN + HIDDEN)
    println(all())
    println(firstName())
    println(Spy().reveal())
}
