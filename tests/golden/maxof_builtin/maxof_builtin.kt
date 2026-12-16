// P-344 (MK-33): `maxOf` / `minOf` of numbers are Go's builtins `max` / `min`. For Double / Float the edge cases are Kotlin's
// (`Math.max` / `Math.min`): a NaN operand gives NaN, -0.0 is less than 0.0. Arguments are evaluated once, left to right.

var calls = 0

fun next(v: Int): Int {
    calls++
    return v * 10 + calls
}

fun clamp(x: Int, lo: Int, hi: Int): Int = maxOf(lo, minOf(x, hi))

fun main() {
    val a = 3
    val b = 7
    println(maxOf(a, b))
    println(minOf(a, b))
    println(maxOf(-1L, 5L))
    println(minOf(Long.MIN_VALUE, 0L))
    val s1: Short = 4
    val s2: Short = -9
    println(maxOf(s1, s2))
    val b1: Byte = -128
    val b2: Byte = 127
    println(minOf(b1, b2))
    println(maxOf(a, b, 5))
    println(minOf(9L, 2L, 4L))
    println(clamp(15, 0, 10))
    println(clamp(-4, 0, 10))
    println(IntArray(maxOf(a * 2, 21)).size)

    val zero = 0.0
    val nan = zero / zero
    val negZero = -0.0
    println(maxOf(nan, 1.0))
    println(maxOf(1.0, nan))
    println(minOf(nan, 1.0))
    println(minOf(1.0, nan))
    println(maxOf(zero, negZero))
    println(maxOf(negZero, zero))
    println(minOf(zero, negZero))
    println(minOf(negZero, zero))
    println(maxOf(-1.0 / zero, -1.0e308))
    println(maxOf(2.5, 1.5, nan))
    println(minOf(0.0, 3.0, -0.0))
    val f1 = 1.5f
    val fz = 0.0f
    val f2 = fz / fz
    println(maxOf(f1, f2))
    println(minOf(f1, 0.5f))

    // Evaluated once each, left to right.
    println(maxOf(next(1), next(2)))
    println(minOf(next(3), calls))
    println(calls)

    // The selector forms over Doubles fold with maxOf / minOf: a NaN anywhere is NaN, -0.0 is less than 0.0.
    val ds = listOf(1.0, nan, 3.0)
    println(ds.maxOf { it })
    println(ds.minOf { it })
    println(ds.maxOfOrNull { it })
    println(listOf(3.0, 1.0, 2.0).maxOf { it * 2.0 })
    println(listOf(3.0, 1.0, 2.0).minOf { it * 2.0 })
    println(listOf(zero, negZero).maxOf { it })
    println(listOf(negZero, zero).maxOf { it })
    println(listOf(zero, negZero).minOf { it })
    println(listOf(negZero, zero).minOf { it })
    println(listOf(negZero, zero).maxOfOrNull { it })
    println(emptyList<Double>().maxOfOrNull { it })

    // Constants only: the result keeps its Kotlin type (Go's untyped `max(1, 2)` would be an `int`).
    val lc = maxOf(1L, 2L)
    println(lc * 3000000000L)
    val fc = minOf(1.5f, 2.5f)
    println(fc)
    println(kotlin.math.max(3L, 4L) * 3000000000L)

    // A `Comparable` that is not a number: `compareTo`, the first argument on a tie.
    println(maxOf("pear", "apple"))
    println(minOf('x', 'c'))
}
