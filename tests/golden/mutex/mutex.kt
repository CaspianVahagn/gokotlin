// Mutex and withLock (ADR-0029 section 8, P-32): the counter of many coroutines is exact, and every way out of the block releases the lock
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.*

// an exception inside the block: the lock is released, the exception goes on
suspend fun failing(m: Mutex) {
    try {
        m.withLock<Unit> { throw IllegalStateException("inside") }
    } catch (e: IllegalStateException) {
        println("caught " + e.message)
    }
}

// a return from inside the block returns from the function and releases the lock
suspend fun early(m: Mutex, stop: Boolean): Int {
    m.withLock {
        if (stop) {
            return 5
        }
        println("not stopped")
    }
    return 6
}

fun main() = runBlocking {
    val m = Mutex()
    var count = 0
    coroutineScope {
        repeat(100) { launch { m.withLock { count += 1 } } }
    }
    println("count=" + count)

    println("early=" + early(m, true) + " locked=" + m.isLocked)
    println("early=" + early(m, false) + " locked=" + m.isLocked)

    failing(m)
    println("after failure locked=" + m.isLocked)

    println("tryLock=" + m.tryLock() + " locked=" + m.isLocked)
    m.unlock()
    println("unlocked=" + m.isLocked)
}
