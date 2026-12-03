// cooperative cancellation (ADR-0029, P-29): delay, yield, isActive, ensureActive, withTimeout, withTimeoutOrNull, NonCancellable, ignored dispatchers.
// Children signal through channels before they are cancelled; the only delays are "far longer than the test" ones that cancellation must cut short, or
// "tiny" ones whose order is never asserted, so the output does not depend on timing.
import kotlinx.coroutines.*

fun main() = runBlocking {
    val ready = Chan<Int>()

    // 1. a delaying child is cancelled: delay throws CancellationException at once instead of sleeping for a minute
    val sleeper = launch {
        try {
            ready.send(1)
            delay(60_000)
            println("not reached")
        } catch (e: CancellationException) {
            println("sleeper cancelled: ${e.message}")
            throw e
        }
    }
    ready.receive()
    sleeper.cancelAndJoin()
    println("sleeper cancelled=${sleeper.isCancelled} completed=${sleeper.isCompleted}")

    // 2. a polling loop (CPU work that never suspends) has to look at isActive
    var polled = 0
    val poller = launch {
        polled++
        ready.send(2)
        while (isActive) {
            polled++
        }
        println("poller left its loop")
    }
    ready.receive()
    poller.cancelAndJoin()
    println("polled at least once: ${polled >= 1}")

    // 3. ensureActive() throws inside a loop that suspends with yield()
    val worker = launch {
        ready.send(3)
        try {
            while (true) {
                ensureActive()
                yield()
            }
        } catch (e: CancellationException) {
            println("worker stopped by ensureActive")
        }
    }
    ready.receive()
    worker.cancelAndJoin()

    // 4. withTimeout that fires, one that does not, withTimeoutOrNull
    try {
        withTimeout(50) { delay(60_000) }
        println("not reached")
    } catch (e: TimeoutCancellationException) {
        println("timeout: ${e.message}")
    }
    println(withTimeout(60_000) { "in time" })
    val late: String? = withTimeoutOrNull(50) {
        delay(60_000)
        "late"
    }
    val early: String? = withTimeoutOrNull(60_000) { "early" }
    println("late=$late early=$early")

    // 5. finally in a cancelled coroutine: a plain suspension throws at once, withContext(NonCancellable) can suspend
    val plain = launch {
        try {
            ready.send(4)
            delay(60_000)
        } finally {
            try {
                delay(1)
                println("plain cleanup finished")
            } catch (e: CancellationException) {
                println("plain cleanup was cancelled")
            }
        }
    }
    ready.receive()
    plain.cancelAndJoin()
    val careful = launch {
        try {
            ready.send(5)
            delay(60_000)
        } finally {
            withContext(NonCancellable) {
                delay(1)
                println("careful cleanup finished")
            }
        }
    }
    ready.receive()
    careful.cancelAndJoin()

    // 6. dispatchers are accepted and ignored
    println(withContext(Dispatchers.IO) { 40 + 2 })
    val onDefault = async(Dispatchers.Default) { "default" }
    launch(Dispatchers.Unconfined) { println("unconfined launch") }.join()
    println(onDefault.await())

    // 7. the context of the coroutine
    println(currentCoroutineContext().isActive)
    println(coroutineContext.isActive)
    currentCoroutineContext().ensureActive()

    // 8. a plain delay that is not cancelled just waits
    delay(5)
    yield()
    println("done")
}
