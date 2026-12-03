// exceptions across goroutines (ADR-0029, P-28): the first failure of a child is rethrown in the parent, the same object, siblings are cancelled,
// later failures are suppressed, async failures arrive at await, a supervisor keeps the rest going. awaitCancellation() is a child that can only end
// by cancellation, so the cases cannot finish unless the sibling cancellation works; no timing is involved.
import kotlinx.coroutines.*

class Boom(message: String) : Exception(message)
class Late(message: String) : Exception(message)

suspend fun failingChild(message: String) {
    throw Boom(message)
}

fun main() = runBlocking {
    // the first failure of a child is thrown by coroutineScope as the same object; the sibling that waits forever is cancelled
    val boom = Boom("first")
    try {
        coroutineScope {
            launch { awaitCancellation() }
            launch { throw boom }
        }
        println("not reached")
    } catch (e: Boom) {
        println("caught ${e.message}, same object: ${e === boom}")
    }

    // the stack of the exception is the child's: the trace shows where it was made, not the parent's frames
    try {
        coroutineScope {
            launch { failingChild("traced") }
        }
    } catch (e: Boom) {
        println("trace names the child: ${e.stackTraceToString().contains("ailingChild")}")
    }

    // a failure of the scope's own block cancels its children as well
    try {
        coroutineScope<Unit> {
            launch { awaitCancellation() }
            throw Boom("from the block")
        }
    } catch (e: Boom) {
        println("caught ${e.message}")
    }

    // a failing grandchild reaches the scope too
    try {
        coroutineScope {
            launch { awaitCancellation() }
            launch {
                launch { throw Boom("grandchild") }
                awaitCancellation()
            }
        }
    } catch (e: Boom) {
        println("caught ${e.message}")
    }

    // a later failure is suppressed by the first: the second child fails while it unwinds from the cancellation
    val first = Boom("one")
    val ready = Chan<Int>()
    try {
        coroutineScope {
            launch {
                try {
                    ready.send(1)
                    awaitCancellation()
                } catch (c: CancellationException) {
                    throw Late("two")
                }
            }
            launch {
                ready.receive()
                throw first
            }
        }
    } catch (e: Boom) {
        println("caught ${e.message} suppressing ${e.suppressed.size} (${e.suppressed[0].message})")
    }

    // a Go panic in a child is an exception like any other
    try {
        coroutineScope {
            launch {
                val xs = listOf(1)
                println(xs[3])
            }
        }
    } catch (e: IndexOutOfBoundsException) {
        println("caught index error")
    }

    // async: the failure fails the scope (also when it is caught at await), and await throws it
    try {
        coroutineScope {
            val d = async<Int> { throw Boom("async") }
            try {
                d.await()
            } catch (e: Boom) {
                println("await threw ${e.message}")
            }
            println("block ends")
        }
    } catch (e: Boom) {
        println("scope threw ${e.message} too")
    }

    // supervisorScope: a failing async only reaches await; a failing launch is printed as uncaught on stderr; the others go on
    val survivors = supervisorScope {
        val bad = async<Int> { throw Boom("supervised") }
        val good = async { 20 }
        val noisy = launch { throw Boom("printed to stderr") }
        noisy.join()
        val caught = try {
            bad.await()
        } catch (e: Boom) {
            -1
        }
        listOf(caught, good.await() + 22, if (noisy.isCancelled) 1 else 0)
    }
    println(survivors)

    // the exception of the supervisor's own block is a failure
    try {
        supervisorScope<Unit> {
            launch { awaitCancellation() }
            throw Boom("supervisor block")
        }
    } catch (e: Boom) {
        println("caught ${e.message}")
    }

    // the parent goes on after a handled failure: the scopes are independent
    println(coroutineScope { async { "still running" }.await() })
}
