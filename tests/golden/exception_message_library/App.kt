package app

import lib.*

class Mine : Named("mine")

class Again(n: Int) : Named("n$n") {
    override val message: String get() = "again " + super.message
}

class Round : Shape() {
    override val message: String = "round"
}

fun show(t: Throwable) = println("$t ${t.message} ${t.cause?.message}")

fun main() {
    println(Bad(3).message.length)
    show(Bad(4))
    println(Named("a").message + "!")
    show(Named("b"))
    println(Mine().message.length)
    show(Mine())
    println(Again(1).message.length)
    show(Again(2))
    val w = Wrapped(Inner())
    println(w.cause.message)
    println(w.cause)
    show(w)
    val s: Shape = Round()
    println(s.message.length)
    show(s)
    try {
        throw Bad(5)
    } catch (e: Bad) {
        println(e.message.uppercase())
    }
}
