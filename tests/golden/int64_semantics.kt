// Intended D1 semantics (Int = Go int, 64-bit). See docs/research/s0-09-int-folding.md.
// Skipped until constant folding is fixed (S0-09a) and Int.MAX_VALUE / Char.code exist in the stdlib (S0-09d).
const val K = 2147483647 + 1
const val K2 = K - 1
const val SH = 1 shl 40
const val SH31 = 1 shl 31
const val MUL = 100000 * 100000
const val LI = 3000000000L.toInt()
const val S = "v=$K"

annotation class An(val v: Int)

@An(2147483647 + 1)
fun annotated() {}

fun dflt(x: Int = 2147483647 + 1): Int = x

fun main() {
    println(K)
    println(K2)
    println(SH)
    println(SH31)
    println(MUL)
    println(LI)
    println(S)
    val a = 2147483647 + 1
    println(a)
    println(1 shl 40)
    println(100000 * 100000)
    println(3000000000L.toInt())
    println("x${2147483647 + 1}")
    println(dflt())
    when (a) {
        2147483647 + 1 -> println("when-const")
        else -> println("when-else")
    }
    println(Int.MAX_VALUE)
    println(Int.MAX_VALUE + 1)
    println('A'.code)
    annotated()
}
