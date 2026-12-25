package app

import lib.Base
import lib.By
import lib.Latest
import lib.P
import lib.Z
import lib.described
import lib.made

class Own<A>(a: A) : Base<A>(a) { override fun opt(): A? = a }
class Mine<A>(val a: A) : P<A?> { override fun next(): A? = a }
fun show(p: P<Int?>) = "${p.next()} ${p.opt()} ${p.next()?.plus(1)}"

fun main() {
    println(show(Z(listOf<Int?>(1)))); println(show(Z(listOf<Int?>()))); println(show(Base<Int?>(2))); println(show(Own<Int?>(3))); println(show(Mine<Int?>(4)))
    println(show(By(listOf<Int?>(5)))); println(show(made(listOf<Int?>(6)))); println(show(object : P<Int?> { override fun next(): Int? = 7 })); println(Own<String?>("s").opt()?.length)
    val l = Latest(listOf<Int?>(8)); println(l.last()); println(l.end() == null); println(Latest<String?>(listOf()).last()); println(described<Int?>(9)); println(handed<Int?>(1))
}
fun <C> handed(x: C): String = "${Latest(listOf(x)).last()} ${described(x)}"
