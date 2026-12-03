// nested timeouts (ADR-0029, P-29): an inner timeout cancels only its own scope, an outer one reaches through the inner ones. The deadlines are 50 ms against a
// minute: no ordering of two deadlines that are close to each other is asserted.
import kotlinx.coroutines.*

suspend fun slow(): String {
    delay(60_000)
    return "slow"
}

fun main() = runBlocking {
    // the inner timeout fires, the outer scope is not cancelled by it
    val outer = withTimeout(60_000) {
        val inner = withTimeoutOrNull(50) { slow() }
        println("inner result=$inner, outer active=$isActive")
        try {
            withTimeout(50) { slow() }
        } catch (e: TimeoutCancellationException) {
            println("inner timeout caught: ${e.message}")
        }
        println("outer still active=$isActive")
        "outer result"
    }
    println(outer)

    // the outer timeout fires while the inner scope waits: the caller of the outer one sees the outer exception
    try {
        withTimeout(50) {
            withTimeout(60_000) { slow() }
        }
        println("not reached")
    } catch (e: TimeoutCancellationException) {
        println("outer timeout: ${e.message}")
    }

    // children of a timed-out scope are cancelled, and have finished before the exception arrives
    try {
        withTimeout(50) {
            launch {
                try {
                    slow()
                } finally {
                    println("child cancelled")
                }
            }
            slow()
        }
    } catch (e: TimeoutCancellationException) {
        println("after the child: ${e.message}")
    }

    // withTimeoutOrNull inside withTimeoutOrNull
    val nested: String? = withTimeoutOrNull(60_000) {
        val inner: String? = withTimeoutOrNull(50) { slow() }
        "inner=$inner"
    }
    println(nested)
    val outerNull: String? = withTimeoutOrNull(50) {
        withTimeoutOrNull(60_000) { slow() }
        "never"
    }
    println("outer null: $outerNull")

    // a timeout that is already over before the block starts, and a timeout of a failing block
    try {
        withTimeout(0) { println("not reached") }
    } catch (e: TimeoutCancellationException) {
        println("zero: ${e.message}")
    }
    try {
        withTimeout<Unit>(60_000) { throw IllegalStateException("the block's own failure") }
    } catch (e: IllegalStateException) {
        println("own failure: ${e.message}, timeout=${e is TimeoutCancellationException}")
    }

    // a timeout in a loop, each one is independent
    var timedOut = 0
    for (i in 1..3) {
        if (withTimeoutOrNull(20) { slow() } == null) timedOut++
    }
    println("timed out $timedOut times")
}
