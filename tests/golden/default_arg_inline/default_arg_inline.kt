// P-390: a default that calls an inline function (the stdlib's or the program's) is inlined where the default was declared; its copy at the call site is
// lowered there, so the inlined locals are renamed against the caller's names (`total`, `it`, `x` below) and a return that is not last becomes a labeled loop

fun countAbove(xs: List<Int>, limit: Int, n: Int = xs.count { it > limit }) = n

inline fun firstPositive(xs: List<Int>): Int {
    for (x in xs) if (x > 0) return x
    return -1
}
fun firstOr(xs: List<Int>, d: Int = firstPositive(xs)) = d

fun twice(s: String, t: String = s.let { it + it }) = t

class Shelf(val base: Int) {
    fun next(k: Int = run { base + 1 }) = k
}

// a default of a default, both inlined
fun outer(xs: List<Int>, m: Int = firstOr(xs) * 10) = m

// a top-level property initializer, an enum entry (with and without the argument), a property initializer and an `init` block of a class
val top = countAbove(listOf(5, 6), 5)

enum class Level(val n: Int = countAbove(listOf(1, 2, -1), 0)) { LOW, HIGH(7) }

class Stock {
    val v = firstOr(listOf(-3, 8))
    val w: Int
    init { w = countAbove(listOf(3), 0) }
}

fun main() {
    val total = 0
    val it = 2
    val x = 7
    println(countAbove(listOf(1, -2, 3), total))
    println(countAbove(listOf(1, -2, 3), it))
    println(firstOr(listOf(-1, x, 3)))
    println(firstOr(listOf()))
    println(twice("ab"))
    println(Shelf(4).next())
    println(outer(listOf(-5, 4)))
    println(top)
    val xs = listOf(x)
    println(firstOr(xs) + firstOr(xs))
    println(Level.LOW.n.toString() + " " + Level.HIGH.n)
    println(Stock().v + Stock().w)
    // a local function, a lambda, a `when` subject
    fun negatives(ys: List<Int>, n: Int = ys.count { it < 0 }) = n
    val f = { ys: List<Int> -> countAbove(ys, 0) }
    println(negatives(listOf(-1, -2, 3)) + f(listOf(4, 5)))
    println(when (val c = firstOr(listOf(0, 1))) { 1 -> "one"; else -> "other $c" })
}
