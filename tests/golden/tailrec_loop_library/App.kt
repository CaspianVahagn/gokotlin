package app

import lib.*

class Fast : Walker(1) { override fun by() = 2 }
tailrec fun twice(n: Int, w: Walker = Fast(), acc: Int = w.walk(n, ArrayList())): Int = if (n == 0) acc else twice(n - 1, w)

fun main() {
    println("${count(5)} ${count(3, 1)} ${count(20_000_000, 0, 1)}")
    val out = ArrayList<() -> Int>(); println(Fast().walk(5, out)); println(out.map { it() }); println(twice(3))
}
