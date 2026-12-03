// Channel, produce, consumeEach (ADR-0029 section 6, P-30): a pipeline, closed-channel exceptions, and the cancellation of a blocked sender and receiver
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.*
import go.runtime.*

// a producer stage: closes its channel when the block ends
fun CoroutineScope.numbers(n: Int): ReceiveChannel<Int> = produce {
    for (i in 1..n) send(i)
}

// a middle stage: a `for` loop over a channel in a suspend function is cancellable
fun CoroutineScope.squares(input: ReceiveChannel<Int>): ReceiveChannel<Int> = produce(2) {
    for (x in input) send(x * x)
}

suspend fun closedChannel() {
    val ch = Channel<String>(2)
    ch.send("a")
    ch.send("b")
    println("close: ${ch.close()}, again: ${ch.close()}")
    // the buffer is still received after close, then the exception
    println(ch.receive())
    println(ch.receiveCatching().getOrNull())
    try {
        ch.receive()
    } catch (e: ClosedReceiveChannelException) {
        println("receive: ${e.message}")
    }
    val r = ch.receiveCatching()
    println("closed=${r.isClosed} success=${r.isSuccess} value=${r.getOrNull()}")
    try {
        ch.send("c")
    } catch (e: ClosedSendChannelException) {
        println("send: ${e.message}")
    }
    // it is a NoSuchElementException and an IllegalStateException
    val failure = runCatching { Channel<Int>().also { it.close() }.receive() }.exceptionOrNull()
    println(failure is NoSuchElementException)
}

fun tryOperations() {
    val ch = Channel<Int>(1)
    println("tryReceive empty: ${ch.tryReceive().isSuccess}")
    println("trySend: ${ch.trySend(1).isSuccess}")
    println("trySend full: ${ch.trySend(2).isSuccess}")
    println("tryReceive: ${ch.tryReceive().getOrNull()}")
    ch.close()
    println("trySend closed: ${ch.trySend(3).isClosed}")
    println("tryReceive closed: ${ch.tryReceive().isClosed}")
}

// a receive that blocks on an empty channel is woken by the cancellation of its coroutine
suspend fun blockedReceiver() = coroutineScope {
    val empty = Channel<Int>()
    val started = Channel<Unit>()
    val job = launch {
        try {
            started.send(Unit)
            empty.receive()
            println("unreachable")
        } finally {
            println("receiver unwound")
        }
    }
    started.receive()
    job.cancelAndJoin()
    println("receiver cancelled: ${job.isCancelled}")
}

// and a send that blocks because nobody receives
suspend fun blockedSender() = coroutineScope {
    val nobody = Channel<Int>()
    val started = Channel<Unit>()
    val job = launch {
        try {
            started.send(Unit)
            nobody.send(1)
            println("unreachable")
        } finally {
            println("sender unwound")
        }
    }
    started.receive()
    job.cancelAndJoin()
    println("sender cancelled: ${job.isCancelled}")
}

// a failing producer cancels the scope: the consumer is woken, the scope throws the producer's exception
suspend fun failingProducer() {
    try {
        coroutineScope {
            val ch = produce<Int> {
                send(1)
                throw IllegalStateException("producer failed")
            }
            for (x in ch) println("got $x")
        }
    } catch (e: IllegalStateException) {
        println("scope threw: ${e.message}")
    }
}

// the raw Go channel and the channel are the same value
suspend fun sameChannel() {
    val raw = Chan<String>(1)
    val ch = raw.asChannel()
    ch.send("through the channel")
    println(raw.receive())
    val back: Chan<String> = ch.asGo()
    back.send("through the raw channel")
    println(ch.receive())
}

// the goroutines of the finished coroutines are gone: counted, with a few turns for the last ones to leave
suspend fun noLeak(before: Int): Boolean {
    repeat(200) {
        if (numGoroutine() <= before) return true
        delay(5)
    }
    return false
}

suspend fun CoroutineScope.plusOne(x: Int): Int = async { x + 1 }.await()

fun fill(out: SendChannel<Int>) {
    out.trySend(9)
}

// the block of produce is a CoroutineScope (async, launch) and a SendChannel (fill(this), channel); the channel closes after its children have ended
suspend fun producerScope() = coroutineScope {
    val ch = produce<Int>(8) {
        send(async { 1 }.await())
        send(plusOne(1))
        fill(this)
        fill(channel)
        launch { send(5) }
    }
    for (x in ch) println("producer scope $x")
}

fun main() = runBlocking<Unit> {
    val before = numGoroutine()
    // a pipeline of two producers and consumeEach
    squares(numbers(5)).consumeEach { println("square $it") }

    closedChannel()
    tryOperations()
    blockedReceiver()
    blockedSender()
    failingProducer()
    sameChannel()
    producerScope()

    // a channel of Unit is a chan struct{}; BUFFERED and RENDEZVOUS are the capacities 64 and 0
    val signal = Channel<Unit>(Channel.BUFFERED)
    signal.send(Unit)
    signal.receive()
    println("capacities ${Channel.RENDEZVOUS} ${Channel.BUFFERED}")

    // many producers into one channel, the total is exact
    val results = Channel<Int>()
    coroutineScope {
        for (id in 1..4) launch { for (i in 1..25) results.send(id) }
        launch {
            var sum = 0
            repeat(100) { sum += results.receive() }
            println("sum $sum")
        }
    }

    // the blocked receiver and sender, the failed producer and the pipeline left no goroutine behind
    println("no leak: ${noLeak(before)}")
}
