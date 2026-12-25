package app

import lib.*

fun main() {
    val p = Pick<Int> { a, xs -> if (xs.isEmpty()) a else xs[0] }
    println(p.pick(4)); println(p.pick(4, 5)); println(zero.two())
    println(second().pick("a", "b", "c")); println(second().pick(null))
    val a = intArrayOf(7, 8)
    println(zero.fill(*a)); println(a[0])
    println(Fill { it[1] = 1; it[1] }.fill(*a)); println(a[1])
    println(Fill(::count).fill(*a))
    val f: (IntArray) -> Int = ::count; println(f(a))
}
