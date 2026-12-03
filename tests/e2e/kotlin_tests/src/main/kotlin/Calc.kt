package calc

import kotlinx.coroutines.*

/** The code under test: plain functions, a class with state and a suspend function. */
fun add(a: Int, b: Int): Int = a + b

internal fun clamp(v: Int, lo: Int, hi: Int): Int = if (v < lo) lo else if (v > hi) hi else v

class Accumulator {
    private var sum = 0
    fun add(n: Int): Accumulator {
        sum += n
        return this
    }
    fun total(): Int = sum
}

suspend fun squares(n: Int): List<Int> = coroutineScope {
    val parts = mutableListOf<Deferred<Int>>()
    for (i in 1..n) parts.add(async { i * i })
    val out = mutableListOf<Int>()
    for (p in parts) out.add(p.await())
    out
}
