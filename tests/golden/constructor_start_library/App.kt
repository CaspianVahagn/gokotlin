package app

import lib.*

class Sub(n: Int) : Middle(n)

class Arguments : Other(log("super argument"))

fun show(a: Int, b: Int) = println("$a $b")

fun main() {
    println("start")
    println(Fin(log("fin")).tag())
    println(Own(log("own")).m)
    println(Sub(log("sub")).k)
    println(Arguments().n)
    println(Gen(log("gen")).v)
    println(inl(log("inl")).tag())
    println(Late(listOf(1).map { log("late") }.size).n)
    show(counter, Counted(1).n)
    println(Quiet(log("quiet")).first())
}
