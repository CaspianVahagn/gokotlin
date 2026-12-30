// P-831: arithmetic over `maxOf` / `minOf` of constants, which Go computes exactly and refuses when it does not fit: the value is Kotlin's
const val MAX = 9223372036854775807L
const val TENTH = 0.1

fun attempt(name: String, f: () -> Any) {
    try { println("$name ${f()}") } catch (e: ArithmeticException) { println("$name by zero") }
}

fun main() {
    println(maxOf(Long.MAX_VALUE, Long.MAX_VALUE) shl 3)
    println(maxOf(Long.MAX_VALUE, 5L) * 4L)
    println(maxOf(MAX, 5L) + 1L)
    println(-minOf(Long.MIN_VALUE, 5L))
    val product = maxOf(Long.MAX_VALUE, 5L) * 4L
    println(product)
    println(maxOf(5uL, 0uL) - 6uL)
    println(maxOf(1000L, 2L).toByte())
    println(maxOf(-1L, -2L).toULong())
    println(maxOf(-1L, -2L) ushr 1)
    // Kotlin rounds after each step
    println(maxOf(TENTH, 0.05) + 0.2)
    println(maxOf(0.1, 0.05) + 0.2)
    println(maxOf(0.1f, 0.05f) + 0.7f)
    println(maxOf(1e300, 1.0) * 1e300)
    println(minOf(0.0, 1.0) * -1.0)
    println(maxOf(7, 2) / maxOf(2, 1))
    attempt("int") { 1 / maxOf(0, 0) }
    attempt("long") { 1L % minOf(0L, 5L) }
    attempt("length") { 5 / ("a" + "b").length.minus(2) }
    attempt("double") { 1.0 / maxOf(0.0, -1.0) }
    // the end of a range that the counter must not pass
    var n = 0
    for (i in Long.MAX_VALUE - 1L..maxOf(Long.MAX_VALUE, 0L)) n++
    println(n)
}
