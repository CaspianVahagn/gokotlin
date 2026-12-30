// P-823: in a cancelled coroutine an operation that need not wait completes, any other throws the cancellation, on every run
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.*

class Broken(message: String) : RuntimeException(message)

const val ROUNDS = 100

fun name(e: Throwable): String = when (e) {
    is Broken -> "Broken ${e.message}"
    is CancellationException -> "cancelled"
    is ClosedSendChannelException -> "ClosedSendChannelException"
    is ClosedReceiveChannelException -> "ClosedReceiveChannelException"
    else -> "other $e"
}

suspend fun result(block: suspend () -> String): String = try {
    block()
} catch (e: Exception) {
    name(e)
}

fun <E> show(r: ChannelResult<E>): String = when {
    r.isSuccess -> "success ${r.getOrNull()}"
    r.isClosed -> "closed ${r.exceptionOrNull()?.let { name(it) }}"
    else -> "failure"
}

// runs block in a coroutine that is cancelled already
suspend fun cancelled(block: suspend () -> Unit) = coroutineScope {
    val started = Channel<Unit>()
    val job = launch {
        started.send(Unit)
        try {
            awaitCancellation()
        } catch (e: CancellationException) {
            block()
        }
    }
    started.receive()
    job.cancelAndJoin()
}

// what op gives on ROUNDS channels, each with a partner that waits for it (or none)
suspend fun rounds(title: String, make: suspend () -> Channel<Int>, partner: (suspend (Channel<Int>) -> Unit)?, op: suspend (Channel<Int>) -> String) = coroutineScope {
    val channels = List(ROUNDS) { make() }
    val partners = launch { if (partner != null) channels.forEach { ch -> launch { partner(ch) } } }
    if (partner != null) delay(200) // much longer than they need to start
    val seen = mutableListOf<String>()
    cancelled { channels.forEach { ch -> seen.add(result { op(ch) }) } }
    partners.cancelAndJoin()
    println("$title: " + seen.groupBy { it }.toList().sortedBy { it.first }.joinToString { "${it.first} x${it.second.size}" })
}

suspend fun state(name: String, partner: (suspend (Channel<Int>) -> Unit)? = null, make: suspend () -> Channel<Int>) {
    rounds("$name, send", make, partner) { it.send(9); "sent" }
    rounds("$name, receive", make, partner) { "got ${it.receive()}" }
    rounds("$name, receiveCatching", make, partner) { show(it.receiveCatching()) }
    rounds("$name, for", make, partner) { ch ->
        val got = mutableListOf<Int>()
        val end = result {
            for (x in ch) got.add(x)
            "end"
        }
        "$got, $end"
    }
}

// the idiom behind it: the last words of a coroutine that was cancelled
suspend fun lastWords() = coroutineScope {
    val log = Channel<String>(ROUNDS)
    val jobs = List(ROUNDS) {
        val started = Channel<Unit>()
        val job = launch {
            try {
                started.send(Unit)
                awaitCancellation()
            } finally {
                log.send("bye")
            }
        }
        started.receive()
        job
    }
    jobs.forEach { it.cancelAndJoin() }
    log.close()
    var n = 0
    for (s in log) n++
    println("last words: $n")
}

// a producer that is cancelled still fills its buffer, and a consumer that is cancelled still empties it
suspend fun producers() = coroutineScope {
    val hand = Channel<ReceiveChannel<Int>>(1)
    val started = Channel<Unit>()
    val job = launch {
        hand.send(produce(capacity = 3) {
            try {
                started.send(Unit)
                awaitCancellation()
            } catch (e: CancellationException) {
                for (i in 1..9) println(result { send(i); "sent $i" })
                throw e
            }
        })
    }
    val ch = hand.receive()
    started.receive()
    job.cancelAndJoin()
    cancelled {
        println(result { ch.consumeEach { println("got $it") }; "end" })
    }
}

fun main() = runBlocking<Unit> {
    state("room") { Channel<Int>(2).also { it.send(1) } }
    state("full") { Channel<Int>(1).also { it.send(1) } }
    state("empty") { Channel<Int>(2) }
    state("nobody waits") { Channel<Int>() }
    state("a receiver waits", { it.receiveCatching() }) { Channel<Int>() }
    state("a sender waits", { it.send(7) }) { Channel<Int>() }
    state("full, a sender waits", { it.send(7) }) { Channel<Int>(1).also { it.send(1) } }
    state("closed") { Channel<Int>(2).also { it.close() } }
    state("closed, not drained") { Channel<Int>(2).also { it.send(1); it.close() } }
    state("closed with a cause") { Channel<Int>(2).also { it.close(Broken("x")) } }
    state("closed with a cause, not drained") { Channel<Int>(2).also { it.send(1); it.close(Broken("x")) } }
    lastWords()
    producers()
}
