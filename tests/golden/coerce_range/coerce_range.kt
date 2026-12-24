// P-474: coerceIn with a minimum above the maximum throws, as in Kotlin (ADR-0059); constant limits in the right order need no check.
class Level(val n: Int) : Comparable<Level> {
    override fun compareTo(other: Level): Int = n - other.n
    override fun toString(): String = "L$n"
}

private var trace = ""

private fun step(name: String, value: Int): Int {
    trace += name
    return value
}

private fun caught(block: () -> Unit) {
    try {
        block()
    } catch (e: IllegalArgumentException) {
        println(e.message)
    }
}

private fun <T : Comparable<T>> clamp(v: T, lo: T, hi: T): T = v.coerceIn(lo, hi)

fun main() {
    val five = step("", 5)
    val three = step("", 3)
    caught { println(1.coerceIn(five, three)) }
    caught { println(9.coerceIn(five, three)) }
    caught { println(1L.coerceIn(five.toLong(), three.toLong())) }
    caught { println(1.0.coerceIn(five.toDouble(), three.toDouble())) }
    caught { println("m".coerceIn("h" + "", "c" + "")) }
    caught { println(Level(3).coerceIn(Level(five), Level(three))) }
    caught { println(clamp(4, five, three)) }
    val small: Short = 4
    val lo: Short = 5
    val hi: Short = 3
    caught { println(small.coerceIn(lo, hi)) }

    // equal limits
    println(1.coerceIn(five, five))
    println("a".coerceIn("b" + "", "b" + ""))
    println(2.5.coerceIn(three.toDouble(), three.toDouble()))
    println(Level(1).coerceIn(Level(3), Level(3)))

    // computed limits in order, each argument once and in Kotlin's order
    println(step("v", 9).coerceIn(step("l", 1), step("h", 7)))
    println(trace)
    trace = ""
    caught { println(step("v", 9).coerceIn(step("l", 7), step("h", 1))) }
    println(trace)

    // the usual mistake: the last index of an empty list
    val empty = listOf<Int>()
    caught { println(0.coerceIn(0, empty.size - 1)) }

    // constant limits: no check in the right order, an exception in the wrong one
    println(15.coerceIn(0, 10))
    println((-3L).coerceIn(-2L, 2L))
    println(2.5.coerceIn(0.0, 1.0))
    println("m".coerceIn("c", "h"))
    caught { println(1.coerceIn(5, 3)) }
    caught { println(1L.coerceIn(5L, -3L)) }
    caught { println(1.0.coerceIn(5.0, 3.0)) }
    caught { println("m".coerceIn("h", "c")) }

    // a NaN limit is above nothing: no exception
    val zero = 0.0
    val nan = zero / zero
    println(1.0.coerceIn(nan, 3.0))
    println(9.0.coerceIn(nan, 3.0))
    println(1.0.coerceIn(3.0, nan))
    println(nan.coerceIn(1.0, 3.0))
}
