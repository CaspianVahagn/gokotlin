package app

import lib.Check
import lib.Grid
import lib.Meters
import lib.Pair2
import lib.Result
import lib.Shelf
import lib.Token
import lib.answer
import lib.count
import lib.found
import lib.largest
import lib.lazyName
import lib.level
import lib.log
import lib.makeTag
import lib.nameOf
import lib.origin
import lib.raise
import lib.tagged
import lib.twice

fun show(r: Result) = when (r) {
    is Result.Ok -> "ok ${r.v}"
    Result.None -> "none"
    else -> "other"
}

fun main() {
    // tagged("a") needs the P-230 helper of a default that calls a private inline function, which fails today (Q907)
    println(tagged("a", "<a>"))
    println(Token.of("t").v + " " + Token(3).v)
    println(origin() + origin(Pair2(1, 2)))
    log("x")
    println(largest(listOf(3, 9, 2)))
    println(count(1, 2, 3))
    println(lazyName)
    raise()
    println(level)
    println("ab".twice)
    println(answer)
    println(Shelf(3).describe())
    println(show(found(2)) + " " + show(found(0)))
    println((Meters(1) + Meters(2)).m)
    val even = Check { it % 2 == 0 }
    println(even.test(4))
    println((Grid(3) at 7).x)
    println(makeTag("t"))
    println(nameOf<String>("s"))
}
