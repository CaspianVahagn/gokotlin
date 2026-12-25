package app

import lib.Op
import lib.P
import lib.Safe
import lib.Y
import lib.Z
import lib.hidden
import lib.yy

class Mine<E>(e: E) : Op<List<E>>(listOf(e)) { override fun f(z: P<List<E>>): String = "mine ${z.next()}" }
class Same<E>(e: E) : Op<List<E>>(listOf(e))
data class Pt(val x: Int)
fun <C> handed(c: C): C = yy(listOf(c), Z(listOf(hidden(c))))

fun main() {
    println(Y(listOf(5, 6)).n()); println(yy(listOf("a"))); println(yy(listOf(Pt(1))))
    println(Safe(3).z.next()); println(Safe("s").get()); println(hidden(4)); println(hidden<Int?>(null)); println(handed("h"))
    println(Mine(1).f()); println(Same("e").f()); println(Op(2).f())
}
