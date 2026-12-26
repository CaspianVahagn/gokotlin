// P-503: rounding, division, equality, closed ranges, `kotlin.random`. The output is that of JVM Kotlin but where `Int` is 64 bit.
import kotlin.math.*
import kotlin.random.Random
import kotlin.random.nextInt

fun f(x: Int): Int { print("f$x "); return x }
fun d(x: Double): Double { print("d$x "); return x }

fun pickLimit(x: Double, lo: Double, hi: Double): Double = x.coerceIn(lo..hi)

fun rounding() {
    for (x in listOf(2.5, -2.5, 0.5, -0.5, 5.5, -5.5, 0.49999999999999994, 1e30, -1e30)) println("${x.roundToInt()} ${x.roundToLong()} ${truncate(x)}")
    try { println(Double.NaN.roundToInt()) } catch (e: IllegalArgumentException) { println(e.message) }
    try { println(Float.NaN.roundToLong()) } catch (e: IllegalArgumentException) { println(e.message) }
    println(Double.POSITIVE_INFINITY.roundToLong() == Long.MAX_VALUE)
    println(2.5f.roundToInt())
    println((-5).absoluteValue + (-5L).absoluteValue + (-2.5).absoluteValue + (-5).sign + 3.sign + 0L.sign + (-2.5).sign)
    println(Double.NaN.sign)
    println(listOf(log2(8.0), log(8.0, 2.0), cbrt(27.0)))
    println(log(8.0, 1.0))
}

fun division() {
    for (a in listOf(-7, 7)) for (b in listOf(3, -3, 1, -1)) print("${a.mod(b)}/${a.floorDiv(b)} ")
    println()
    println(Long.MIN_VALUE.mod(-1L))
    println(Long.MIN_VALUE.floorDiv(-1L))
    println((-7.5).mod(2.0))
    println(7.5.mod(-2.0))
    try { println(f(1).mod(f(0))) } catch (e: ArithmeticException) { println("zero") }
    try { println(1.floorDiv(0)) } catch (e: ArithmeticException) { println("zero") }
    println(listOf(5.countOneBits(), 8.countTrailingZeroBits(), 8L.countLeadingZeroBits(), 5.takeHighestOneBit(), 12.takeLowestOneBit()))
}

fun equality() {
    println(5.equals(5))
    println(0.0.equals(-0.0))
    println(Double.NaN.equals(Double.NaN))
    println('a'.equals('A'))
    val x: Any? = 1
    val n: Int? = null
    println("a".equals(x))
    println(1.equals(x))
    println(1.equals(n))
    println(1L.equals(x))
}

fun ranges() {
    println((1.0..2.0).contains(1.5))
    println(1.5 in 1.0..2.0)
    println(1.5 !in 1.0..2.0)
    println(Double.NaN in 1.0..2.0)
    println(Double.NaN !in 1.0..2.0)
    println(-0.0 in 0.0..1.0)
    println(2.0 in 2.0..1.0)
    println(2.0 in 1.0..<2.0)
    println(d(1.5) in d(1.0)..d(2.0))
    println()
    println("b" in "a".."c")
    println("d" !in "a".."c")
    val r = 0.0..1.0
    println(0.5 in r)
    println("${r.start} ${r.endInclusive} ${r.isEmpty()} $r")
    println(r)
    println((2.0..1.0).isEmpty())
    println((0.0..Double.NaN).isEmpty())
    println(3.coerceIn(1..2))
    println(0.coerceIn(1..2))
    println(5L.coerceIn(1L..9L))
    println(5.0.coerceIn(0.0..1.0))
    println((-0.0).coerceIn(0.0..1.0))
    println(pickLimit(-3.0, -1.0, 1.0))
    println(5.0.coerceIn(r))
    println("m".coerceIn("a".."c"))
    try { println(3.coerceIn(2..1)) } catch (e: IllegalArgumentException) { println(e.message) }
    try { println(3.0.coerceIn(2.0..1.0)) } catch (e: IllegalArgumentException) { println(e.message) }
    val v = 7
    println(when (v.toDouble()) { in 0.0..5.0 -> "low"; in 5.0..10.0 -> "high"; else -> "no" })
}

fun <T : Comparable<T>> between(x: T, a: T, b: T): Boolean = x in a..b

fun random() {
    println(Random.nextInt(5) < 5)
    println(Random(1).nextInt(1, 2))
    println(kotlin.random.Random.Default.nextInt(3, 4))
    val a = Random(42)
    val b = Random(42L)
    println(List(5) { a.nextInt(100) } == List(5) { b.nextInt(100) })
    println(a.nextDouble() < 1.0 && a.nextDouble(2.0, 3.0) >= 2.0 && a.nextFloat() < 1f && a.nextLong(5L) < 5L)
    println(Random.nextBytes(4).size)
    println(Random.nextInt(1..1))
    println("abc".random() in "abc")
    println(listOf(1, 2, 3).shuffled().size)
    println(listOf(1, 2, 3).random() > 0)
    println(emptyList<Int>().randomOrNull())
    println(mutableListOf(3, 1, 2).apply { shuffle() }.size)
    println((1..5).random() in 1..5)
    println(('a'..'c').random() <= 'c')
    println((1..5).shuffled().sorted())
    println(setOf(7).random())
    println(intArrayOf(7).random() + arrayOf(1).random())
    val arr = intArrayOf(1, 2, 3)
    arr.shuffle()
    println(arr.sorted())
    try { println(Random.nextInt(0)) } catch (e: IllegalArgumentException) { println("empty") }
    try { println(emptyList<Int>().random()) } catch (e: NoSuchElementException) { println("none") }
    try { println((1..0).random()) } catch (e: NoSuchElementException) { println("none") }
}

fun main() {
    rounding(); division(); equality(); ranges()
    println(between(2, 1, 3))
    println(between("x", "a", "c"))
    random()
}
