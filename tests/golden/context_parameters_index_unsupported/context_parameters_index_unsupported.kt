// P-810: Kotlin 2.5 passes no context to the get and set of `x[i] += v` (kotlinc fails on it); `x[i]++` and `x[i] = v` are fine.
class Bag(val xs: MutableList<Int>)
context(n: Int) operator fun Bag.get(i: Int): Int = xs[i] + n
context(n: Int) operator fun Bag.set(i: Int, v: Int) { xs[i] = v }
class Row { context(n: Int) operator fun get(i: Int): Int = i + n; context(n: Int) operator fun set(i: Int, v: Int) {} }

fun main() {
    with(5) {
        val b = Bag(mutableListOf(1, 2))
        b[1] = b[1] + 3
        b[1] += 3
        val r = Row()
        r[2]++
        r[2] -= 1
        println(b[1])
    }
}
