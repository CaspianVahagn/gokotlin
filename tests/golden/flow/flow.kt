// a minimal cold Flow (ADR-0029 section 9, P-33): operators, a cold body, the stop of take, an exception in the collector, cancellation of the collector
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

fun numbers(): Flow<Int> = flow {
    println("body starts")
    for (i in 1..5) {
        println("emit $i")
        emit(i)
    }
    println("body ends")
}

suspend fun operators() {
    val chain = numbers()
        .map { it * 10 }
        .filter { it != 30 }
        .onEach { println("  onEach $it") }
        .drop(1)
    println("built, nothing has run")
    println(chain.toList())
    println("count ${chain.count()}")
}

suspend fun cold() {
    val f = flow {
        println("body runs")
        emit("a")
    }
    f.collect { println("first collect $it") }
    f.collect { println("second collect $it") }
}

// take stops the producer after the last value; the finally block of the body runs, the code after the loop does not
suspend fun takeStops() {
    val producer = flow {
        try {
            var i = 0
            while (true) {
                i++
                emit(i)
            }
        } finally {
            println("producer finally")
        }
        println("unreachable")
    }
    println(producer.take(3).toList())
    println(producer.take(2).take(5).map { it * it }.toList())
    println("first ${producer.first()}")
}

suspend fun transforms() {
    val f = listOf(1, 2, 3).asFlow().transform { value ->
        emit("<$value>")
        if (value % 2 == 1) emit("odd")
    }
    println(f.toList())
}

// an exception of the collector comes out of emit, in the flow's body, and goes on from there
suspend fun collectorThrows() {
    val f = flow {
        try {
            emit(1)
            emit(2)
        } catch (e: IllegalStateException) {
            println("body saw: ${e.message}")
            throw e
        }
    }
    try {
        f.collect { value ->
            println("collected $value")
            if (value == 1) throw IllegalStateException("collector failed")
        }
    } catch (e: IllegalStateException) {
        println("caller saw: ${e.message}")
    }
}

// a collecting coroutine that is cancelled ends the flow at its next emit, though the flow never suspends itself
suspend fun cancelled() = coroutineScope {
    val started = kotlinx.coroutines.channels.Channel<Unit>()
    val endless = flow {
        var i = 0
        try {
            while (true) emit(i++)
        } finally {
            println("endless flow unwound")
        }
    }
    val job = launch {
        endless.collect { value ->
            if (value == 3) started.send(Unit)
            yield()
        }
    }
    started.receive()
    job.cancelAndJoin()
    println("collector cancelled: ${job.isCancelled}")
}

suspend fun launched() = coroutineScope {
    val job = flowOf3().onEach { println("launched $it") }.launchIn(this)
    job.join()
    println("launchIn done")
}

fun flowOf3(): Flow<Int> = listOf(7, 8, 9).asFlow().flowOn(Dispatchers.IO)

fun main() = runBlocking<Unit> {
    operators()
    cold()
    takeStops()
    transforms()
    collectorThrows()
    cancelled()
    launched()
    try {
        numbers().take(0)
    } catch (e: IllegalArgumentException) {
        println(e.message)
    }
    try {
        flow<Int> { }.first()
    } catch (e: NoSuchElementException) {
        println(e.message)
    }
}
