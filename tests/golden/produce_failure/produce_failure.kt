// P-787: a producer that fails, or is cancelled, closes its channel with the exception, so that a consumer outside of its scope gets the end
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.*

class Broken(message: String) : RuntimeException(message)

fun CoroutineScope.numbers(n: Int, capacity: Int = 0): ReceiveChannel<Int> = produce(capacity = capacity) {
    for (i in 1..n) send(i)
    throw Broken("after $n")
}

// the channel that make starts in a scope of its own; the failure ends there, the consumer is outside
fun CoroutineScope.elsewhere(channels: SendChannel<ReceiveChannel<Int>>, make: CoroutineScope.() -> ReceiveChannel<Int>): Job = launch {
    try {
        coroutineScope { channels.trySend(make()) } // send would throw when the producer has failed by now
    } catch (e: Broken) {
        // the consumer reports it
    }
}

suspend fun report(name: String, consume: suspend () -> Unit) {
    try {
        consume()
        println("$name: ended")
    } catch (e: CancellationException) {
        println("$name: cancelled, cause ${e.cause?.message}")
    } catch (e: Broken) {
        println("$name: ${e.message}")
    }
}

// a consumer that runs beside the producer
suspend fun beside(name: String, make: CoroutineScope.() -> ReceiveChannel<Int>, consume: suspend (ReceiveChannel<Int>) -> Unit) = coroutineScope {
    val channels = Channel<ReceiveChannel<Int>>(1)
    val owner = elsewhere(channels, make)
    report(name) { consume(channels.receive()) }
    owner.join()
}

// a consumer that starts when the scope of the producer has ended
suspend fun afterwards(name: String, make: CoroutineScope.() -> ReceiveChannel<Int>, consume: suspend (ReceiveChannel<Int>) -> Unit) = coroutineScope {
    val channels = Channel<ReceiveChannel<Int>>(1)
    elsewhere(channels, make).join()
    report(name) { consume(channels.receive()) }
}

suspend fun failed() {
    beside("for", { numbers(2) }) { ch -> for (x in ch) println("got $x") }
    beside("receive", { numbers(1) }) { ch ->
        println("got ${ch.receive()}")
        ch.receive()
    }
    beside("consumeEach", { numbers(1) }) { ch -> ch.consumeEach { println("got $it") } }
    beside("receiveCatching", { numbers(1) }) { ch ->
        println("got ${ch.receiveCatching().getOrNull()}")
        val end = ch.receiveCatching()
        println("closed ${end.isClosed}, ${end.exceptionOrNull()?.message}")
        end.getOrThrow()
    }
    // the buffer comes first
    afterwards("buffered", { numbers(3, capacity = 5) }) { ch -> for (x in ch) println("got $x") }
    afterwards("tryReceive", { numbers(1, capacity = 1) }) { ch ->
        println("got ${ch.tryReceive().getOrNull()}")
        println("closed ${ch.tryReceive().isClosed}, ${ch.tryReceive().exceptionOrNull()?.message}")
    }
    beside("four consumers", { numbers(20) }) { ch ->
        coroutineScope {
            val counts = List(4) {
                async {
                    var n = 0
                    try {
                        for (x in ch) n++
                    } catch (e: Broken) {
                        n += 100
                    }
                    n
                }
            }
            println("counted ${counts.awaitAll().sum()}")
        }
    }
    // the failure goes through a second producer
    beside("pipeline", { numbers(2) }) { first ->
        beside("second stage", { produce { for (x in first) send(x * 10) } }) { second -> for (x in second) println("got $x") }
    }
    beside("failing child", { produce { launch { send(1); throw Broken("child") } } }) { ch -> for (x in ch) println("got $x") }
}

suspend fun cancelled() {
    afterwards("cancelled by a sibling", {
        val sent = Channel<Unit>()
        val ch = produce(capacity = 2) { send(1); sent.send(Unit); awaitCancellation() }
        launch { sent.receive(); throw Broken("sibling") }
        ch
    }) { ch -> for (x in ch) println("got $x") }
    afterwards("cancelled by itself", { produce(capacity = 2) { send(1); throw CancellationException("own") } }) { ch -> for (x in ch) println("got $x") }
    // a producer that never starts
    coroutineScope {
        val channels = Channel<ReceiveChannel<Int>>(1)
        val started = Channel<Unit>()
        val job = launch {
            try {
                started.send(Unit)
                awaitCancellation()
            } finally {
                channels.trySend(produce { send(1) })
            }
        }
        started.receive()
        job.cancelAndJoin()
        report("in a cancelled scope") { for (x in channels.receive()) println("got $x") }
    }
}

// a consumer in the scope of the producer is cancelled with it, on every run
suspend fun sameScope() {
    report("scope") {
        coroutineScope {
            val taken = Channel<Unit>()
            val ch = produce { send(1); taken.receive(); throw Broken("after the first") }
            report("consumer in the scope") {
                for (x in ch) {
                    println("got $x")
                    taken.send(Unit)
                }
            }
        }
    }
    // in a supervisorScope nothing else is cancelled: only the channel tells
    supervisorScope {
        report("supervised") { for (x in numbers(1)) println("got $x") }
        report("next") { for (x in produce { send(2) }) println("got $x") }
    }
}

suspend fun closedByTheBlock() {
    afterwards("closed, then failed", { produce(capacity = 1) { send(1); close(); throw Broken("late") } }) { ch -> for (x in ch) println("got $x") }
    afterwards("closed with a cause", {
        produce(capacity = 1) {
            send(1)
            close(Broken("first"))
            throw Broken("second")
        }
    }) { ch -> for (x in ch) println("got $x") }
}

fun main() = runBlocking<Unit> {
    failed()
    cancelled()
    sameScope()
    closedByTheBlock()
}
