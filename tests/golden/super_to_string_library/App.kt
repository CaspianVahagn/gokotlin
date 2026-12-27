package app

import lib.*

class Mine : Failed("mine") {
    override fun toString() = "Mine " + super.toString()
}

class Again : Told() {
    override fun toString() = "Again " + super.toString()
}

class Own : Plain(1) {
    override fun toString() = "Own " + super.toString().substringBefore("@")
    override fun hashCode() = super.hashCode()
}

class Sub : Printed(2) {
    override fun toString() = "Sub " + super.toString()
}

fun main() {
    println(Mine())
    println(runCatching<Int> { throw Mine() })
    println(Again())
    println(Own())
    val o = Own()
    println(o.hashCode() == o.hashCode())
    println(Sub())
    println(Printed(3))
}
