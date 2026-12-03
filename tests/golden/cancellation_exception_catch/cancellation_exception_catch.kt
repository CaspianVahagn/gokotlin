// CancellationException is an IllegalStateException, so `catch (e: Exception)` catches it (ADR-0029, owner decision 2): the trap, and how a catch avoids it.
// The children tell the parent that they are suspended through a channel, so that the output does not depend on timing.
import kotlinx.coroutines.*

class StopWork(message: String) : CancellationException(message)

fun main() = runBlocking {
    val ready = Chan<Int>()

    // 1. catch (e: Exception) swallows the cancellation: the child goes on and ends normally from its own point of view
    val swallower = launch {
        try {
            ready.send(1)
            awaitCancellation()
        } catch (e: Exception) {
            println("swallowed: ${e.message}")
        }
        println("swallower continues")
    }
    ready.receive()
    swallower.cancelAndJoin()
    println("swallower cancelled=${swallower.isCancelled}")

    // 2. the usual catch rethrows; finally runs on the way out
    val polite = launch {
        try {
            ready.send(2)
            awaitCancellation()
        } catch (e: CancellationException) {
            println("polite: cleaning up")
            throw e
        } finally {
            println("polite: finally")
        }
    }
    ready.receive()
    polite.cancelAndJoin()
    println("polite cancelled=${polite.isCancelled}")

    // 3. the class hierarchy
    val seen = Chan<Boolean>(3)
    val probe = launch {
        try {
            ready.send(3)
            awaitCancellation()
        } catch (e: CancellationException) {
            seen.send(e is IllegalStateException)
            seen.send(e is RuntimeException)
            seen.send(e is TimeoutCancellationException)
        }
    }
    ready.receive()
    probe.cancelAndJoin()
    println("is IllegalStateException=${seen.receive()} is RuntimeException=${seen.receive()} is Timeout=${seen.receive()}")

    // 4. a CancellationException that a coroutine throws itself ends only that coroutine; the scope does not fail
    coroutineScope {
        launch { throw StopWork("stop this one") }
        launch { println("sibling is not affected") }
    }
    println("scope completed")

    // 5. thrown by the block of a scope it is an exception like any other
    try {
        coroutineScope<Unit> { throw StopWork("block stopped") }
    } catch (e: CancellationException) {
        println("caught ${e.message}")
    }
}
