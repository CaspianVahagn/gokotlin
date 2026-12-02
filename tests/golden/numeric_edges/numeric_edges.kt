// P-12 part 1: constant floating division by zero (Q37), constant integer division by zero (Q37), masked shift counts (Q38),
// saturating Double.toLong() / toInt() (Q38), Double / Float / Char boxed into Any (Q39).
fun main() {
    // Q37: a constant division by 0.0 is an Infinity or NaN, not a Go compile error
    val inf = 1.0 / 0.0
    val ninf = -1.0 / 0.0
    val nan = 0.0 / 0.0
    println(inf)
    println(ninf)
    println(nan)
    val f = 1.0f / 0.0f
    println(f)
    val x = 2.5
    println(x / 0.0)

    // Q37: constant arithmetic is IEEE, not Go's exact constant evaluation
    println(0.1 + 0.2)
    println(1e308 * 10)
    println(1e38f * 10f)
    println(0.5 + 0.25)

    // Q37: a constant integer division by zero throws at run time
    try {
        println(10 / 0)
    } catch (e: ArithmeticException) {
        println("caught ${e.message}")
    }
    try {
        println(10L % 0L)
    } catch (e: ArithmeticException) {
        println("caught ${e.message}")
    }
    val n = 7
    try {
        println(n / 0)
    } catch (e: ArithmeticException) {
        println("caught ${e.message}")
    }

    // Q38: the shift count is masked to 64 bits, a negative count does not panic
    val a = 5
    val big = 70
    val neg = -1
    println(a shl 3)
    println(a shl 70)
    println(a shl big)
    println(1L shl big)
    println(-8 shr big)
    println(256 ushr big)
    println(256L ushr 66)
    println((1 shl neg) < 0)
    println(-1L shr neg)

    // Q38: Double.toInt() / toLong() saturate, NaN is 0
    val huge = 1e30
    val d = 3.99
    val notANumber = nan * 2.0
    println(huge.toLong())
    println((-huge).toLong())
    println(notANumber.toLong())
    println(notANumber.toInt())
    println(d.toInt())
    println((-d).toInt())
    val fl = 2.9f
    println(fl.toInt())
    println(inf.toLong())

    // Q39: boxed Double, Float and Char print as Kotlin does
    val boxedDouble: Any = 2.5
    val boxedWhole: Any = 5.0
    val boxedFloat: Any = 1.5f
    val boxedChar: Any = 'x'
    val boxedBig: Any = 1e10
    println(boxedDouble)
    println(boxedWhole)
    println(boxedFloat)
    println(boxedChar)
    println(boxedBig)
    println("$boxedDouble $boxedWhole $boxedChar")
    val anys: List<Any> = listOf(1.5, 'c', 2.0f, 3, "s")
    println(anys)
    val chars = listOf('a', 'b')
    println(chars)
}
