package app

import lib.*

fun show(a: Int, b: Int) = println("$a $b")

fun main() {
    println("start")
    println(Fun.g(log("fun")))
    println(Reordered.g(b = log("b"), a = log("aa")))
    Prop.v = log("prop")
    Prop.v += log("prop more")
    println(Prop.v)
    println(Derived.g(log("derived")))
    println(Face.g(log("face")))
    println(inl(log("inl")))
    println(Entry.g(Color.GREEN))
    show(counter, Counted.g(1))
    println(Quiet.g(log("quiet")))
    println(Filled.g(Filled.g(log("nested"), 1)))
    println(Filled.g(try { log("try") } catch (e: IllegalStateException) { 0 }))
    println(Filled.two(log("two").let { it + 1 }))
    println(Filled.own(if (counter > 0) log("own") else 0))
    println(Filled?.g(log("safe")))
    Filled[log("i")] += 2
    println(Filling.g(log("enum").let { it + 1 }))
    println(total(Ruler, log("measured").let { it + 1 }))
}
