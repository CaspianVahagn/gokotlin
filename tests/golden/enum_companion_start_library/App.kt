package app

import lib.*

enum class Own { A; companion object { init { println("Own") } } }

fun show(a: Int, b: Any, c: Int) = println("$a $b $c")

fun main() {
    println("start")
    show(log("first"), Level.LOW, log("last"))
    println(Level.LOW.next())
    println(level())
    println(measure { it.ordinal })
    println(Mode.of(log("argument")))
    println(ByName.valueOf("A"))
    println(Code.X)
    println(Code.of(2))
    println(Id(log("id")).n)
    println(Key("key").s)
    println(Own.A)
}
