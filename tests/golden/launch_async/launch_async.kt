// launch, async and await (ADR-0029, P-28): handles, results, join; ordering only through join / await / channels, never through time
import kotlinx.coroutines.*

suspend fun slowSquare(n: Int): Int {
    yieldPoint()
    return n * n
}

// a suspension point of its own: join of a finished job returns at once
suspend fun yieldPoint() {
    coroutineScope { launch { } }
}

class Worker(val name: String) {
    suspend fun work(n: Int): String = "$name:${slowSquare(n)}"
}

fun main() = runBlocking {
    // async/await: results come back in the order that they are awaited
    val first = async { slowSquare(3) }
    val second = async { slowSquare(4) }
    println("first=${first.await()} second=${second.await()}")

    // a Deferred is a Job
    val d: Deferred<String> = async { "done" }
    val asJob: Job = d
    asJob.join()
    println("completed=${asJob.isCompleted} cancelled=${asJob.isCancelled} value=${d.await()}")

    // launch with a channel: the receiver waits for the value, no sleep
    val results = Chan<String>()
    val producer = launch {
        val w = Worker("w1")
        results.send(w.work(5))
    }
    println(results.receive())
    producer.join()
    println("producer active=${producer.isActive}")

    // Unit async
    val log = Chan<String>(1)
    val unit: Deferred<Unit> = async { log.send("side effect") }
    unit.await()
    println(log.receive())

    // awaitAll and joinAll
    val squares = listOf(1, 2, 3).map { n -> async { slowSquare(n) } }
    println(squares.awaitAll())
    println(awaitAll(async { 1 }, async { 2 }))
    val a = launch { }
    val b = launch { }
    joinAll(a, b)
    println("joined ${a.isCompleted && b.isCompleted}")

    // nested: a launched coroutine starts its own children and waits for them
    var out = 0
    val outer = launch {
        val x = async { slowSquare(2) }
        val y = async { slowSquare(5) }
        out = x.await() + y.await()
    }
    outer.join()
    println("out=$out")

    // cancel() makes a suspended child stop at its suspension point; join returns, the parent goes on
    val waiting = launch {
        awaitCancellation()
    }
    waiting.cancel()
    waiting.join()
    println("cancelled=${waiting.isCancelled} active=${waiting.isActive}")
}
