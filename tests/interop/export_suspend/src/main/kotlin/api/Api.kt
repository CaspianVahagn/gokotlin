package api

import core.Counter
import core.fetch
import core.slowFetch

// Kotlin code of another package calls the wrapper: a cancelled ctx is the CancellationException again, so the coroutine ends as cancelled
suspend fun relay(n: Int): Int = fetch(n) + 1

suspend fun relaySlow(n: Int): String =
    try {
        slowFetch(n).toString()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    }

suspend fun bump(c: Counter): Int = c.add(2)
