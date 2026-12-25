// P-504 (ADR-0063): a constant format becomes a string template or an fmt.Sprintf of basic values. Expected output from JVM Kotlin with Locale.ROOT.
// Differences from the JVM: an Int has 64 bits, so `%x` of a negative one has 16 digits; widths and precisions count code points, not UTF-16 units.
const val PRICE = "%.2f EUR"
const val HEAD = "%-6s|%6s|"

data class Point(val x: Int, val y: Int)

class Counter {
    var n = 0
    fun next(): Int {
        n++
        return n
    }
    fun total() = "%d then %d then %d".format(n, next(), n)
    fun width() = "%3d|%3d|%3d".format(n, next(), n)
}

fun trace(name: String, v: Int): Int {
    println("eval $name")
    return v
}

fun rounding(values: List<Double>) {
    for (v in values) println("%.0f %.1f %.2f %.3f %e %.2e".format(v, v, v, v, v, v))
}

fun numbers(n: Int, l: Long, b: Byte, s: Short) {
    println("%d %d %d %d".format(n, l, b, s))
    println("%05d|%-5d|%5d|%+d|%+05d".format(n, n, n, n, n))
    println("%,d|%,12d|%-,12d|%0,12d|%+,d".format(n, n, n, n, n))
    println("%x %X %o %08x %-6x|".format(n, n, n, n, n))
    println("%x %x %x %x %o".format(n, l, b, s, b))
}

fun floats(d: Double, f: Float) {
    println("%f %.2f %10.3f|%-10.1f|%010.2f %+.2f %,.2f %+,012.1f".format(d, d, d, d, d, d, d, d))
    println("%E %.3E %12.4e|%012.2e".format(d, d, d, d))
    println("%.2f %.10f %e".format(f, f, f))
}

fun nulls(i: Int?, d: Double?, f: Float?, s: String?, c: Char?, b: Boolean?, a: Any?) {
    println("%d|%5d|%,d|%+05d".format(i, i, i, i))
    println("%.2f|%8.2f|%f|%08.1f".format(d, d, d, d))
    println("%.3e|%.2f".format(f, f))
    println("%s|%c|%b|%5s|%.2s|%s".format(s, c, b, s, s, a))
}

fun nullLiteral() {
    // a first argument `null` would be the Locale on the JVM
    println("%s|%d|%5d|%.2f|%5.1f|%b|%.2s|%E".format(1, null, null, null, null, null, null, null))
    println("%x|%X|%5x|%05d|%08.2f".format(null as Int?, null as Int?, null as Long?, null as Int?, null as Double?))
}

fun texts(s: String, c: Char, code: Int, flag: Boolean, items: List<String>, p: Point) {
    println("[%s] [%5s] [%-5s] [%.2s] [%6.3s]".format(s, s, s, s, s))
    println("%c%c %3c|%-3c|".format(c, code, c, code))
    println("%b %b %-7b| %.1b".format(flag, !flag, flag, flag))
    println("%s %s %s".format(items, p, 1.5f))
    println("%s=%s".format("é", "\uD83D\uDE00"))
    println("%3s|%-3s|".format("é", "\uD83D\uDE00"))
}

fun main() {
    println("%d-%s".format(3, "x"))
    println("%.2f".format(1.005))
    println("%05d|%-5s|%5s".format(42, "ab", "cd"))
    println("%x".format(255))
    println(String.format("%d", 3))
    println(PRICE.format(2.675))
    println(String.format(HEAD, "a", ""))
    println("100%% of %d%n%s".format(5, "done"))
    println("no arguments, 50%%".format())
    println("".format())
    println("%2\$s %s %s %1\$s".format("a", "b"))
    // every argument is evaluated once, left to right, also an unused and a repeated one
    println("%2\$s/%2\$s".format(trace("first", 1), trace("second", 2)))
    println("%3\$d %1\$05d".format(trace("a", 1), trace("b", 2), trace("c", 3)))
    val words = mutableListOf("a")
    println("%s %s".format(words, words.add("b")))
    var x = 1
    println("%d %d".format(x, x++))
    println("%5d|%5d".format(x, x++))
    println(Counter().total())
    println(Counter().width())
    println(listOf(1.0, 2.5).map { "%.1f%%".format(it) }.joinToString())

    rounding(listOf(0.0, -0.0, 0.5, 1.5, 2.5, 0.125, 1.005, -1.005, 2.675, 9.995, -0.001, 1e21, 1e-7, 4.9e-324, 123456789.125))
    rounding(listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY))
    numbers(1234567, -9223372036854775807L, 100.toByte(), 1000.toShort())
    numbers(0, 12L, 7.toByte(), 3.toShort())
    println("%,d %,d %d".format(Long.MIN_VALUE, -123, -5))
    println("%x %X %o %x".format((-1).toByte(), (-2).toShort(), 8, Long.MIN_VALUE))
    floats(1234567.875, 1.005f)
    floats(-12.0, 0.1f)
    floats(-0.0, -3.45f)
    floats(Double.NaN, Float.POSITIVE_INFINITY)
    floats(Double.NEGATIVE_INFINITY, Float.NaN)
    nulls(null, null, null, null, null, null, null)
    nulls(12345, 2.5, 1.5f, "text", 'c', false, 7)
    nullLiteral()
    texts("abcdef", 'x', 0x1F600, true, listOf("a", "b"), Point(1, 2))
    texts("", 'é', 65, false, listOf(), Point(0, 0))
    try {
        println("%c".format(x - 100))
    } catch (e: IllegalArgumentException) {
        println("IllegalArgumentException")
    }
}
