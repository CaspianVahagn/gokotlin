// P-424 (Q1075): a name of the program never hides a Go builtin (`max`, `min`, `clear`, `close`, ...): it is escaped like `len` (`max_`); the exported Go name is unchanged
private val close = 3

private fun max(a: Int, b: Int): Int = if (a > b) a else b

fun min(a: Int, b: Int): Int = if (a < b) a else b

fun pick(min: Int, other: Int): Int = minOf(min, other)

fun main() {
    val max = 10
    println(maxOf(3, 4) + max)

    val m = mutableMapOf("a" to 1)
    val clear = m.size
    m.clear()
    val big = mutableMapOf(1 to 2)
    big.remove(1)
    println("$clear ${m.size}")

    // a lambda named like the builtin that the stdlib's `maxOf` writes
    val maxFn = { a: Int, b: Int -> if (a > b) a else b }
    val delete = maxFn
    val close2 = delete(0, 0)
    println(delete(1, 2) + minOf(5, 6) + close2)

    println(pick(8, 2) + max(1, 9) + min(7, 3) + close)
}
