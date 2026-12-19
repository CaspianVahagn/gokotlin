// P-408: an explicit `a.compareTo(b) <op> 0` of a Double / Float is Double.compareTo's total order (NaN greatest and equal to itself, -0.0 < 0.0),
// as a bare `a.compareTo(b)` is; the operators `a < b` stay IEEE (as in Kotlin), and an integer compareTo stays Go's comparison.
fun cmp(a: Double, b: Double) = listOf(a.compareTo(b) > 0, a.compareTo(b) < 0, a.compareTo(b) >= 0, a.compareTo(b) <= 0, a.compareTo(b) == 0, a.compareTo(b) != 0)

fun cmpF(a: Float, b: Float) = listOf(a.compareTo(b) > 0, a.compareTo(b) < 0, a.compareTo(b) >= 0, a.compareTo(b) <= 0, a.compareTo(b) == 0, a.compareTo(b) != 0)

fun ops(a: Double, b: Double) = listOf(a > b, a < b, a >= b, a <= b, a == b, a != b)

fun ints(a: Int, b: Int) = listOf(a.compareTo(b) > 0, a.compareTo(b) <= 0, a.compareTo(b) == 0)

fun main() {
    val nan = 0.0 / 0.0
    val nanF = 0.0f / 0.0f
    println(nan.compareTo(1.0) > 0)
    println(1.0.compareTo(nan) < 0)
    println(nan.compareTo(nan) == 0)
    println((-0.0).compareTo(0.0) < 0)
    println(nanF.compareTo(1.0f) > 0)
    println(1.0f.compareTo(nanF) < 0)
    println(nanF.compareTo(nanF) == 0)
    println((-0.0f).compareTo(0.0f) < 0)
    // the operators stay IEEE
    println(nan > 1.0)
    println(nan == nan)
    println(-0.0 < 0.0)
    println(nanF > 1.0f)
    println(cmp(nan, 1.0))
    println(cmp(1.0, nan))
    println(cmp(nan, nan))
    println(cmp(-0.0, 0.0))
    println(cmp(2.0, 1.0))
    println(cmpF(nanF, 1.0f))
    println(cmpF(-0.0f, 0.0f))
    println(ops(nan, 1.0))
    println(ops(-0.0, 0.0))
    // mixed operand types meet in the wider one
    val i = 1
    println(nan.compareTo(i) > 0)
    println(nanF.compareTo(1.0) > 0)
    println(nan > i)
    println(ints(2, 1))
    // the Double key overloads of maxBy / minBy (P-402) through `compareTo(...) > 0`
    val ps = listOf(1.0, nan, 3.0)
    println(ps.maxBy { it })
    println(ps.minBy { it })
    println(listOf(0.0, -0.0).minBy { it })
}
