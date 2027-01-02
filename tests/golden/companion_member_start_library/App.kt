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
}
