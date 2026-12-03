// structured concurrency (ADR-0029, P-28): coroutineScope waits for its children, runBlocking too; the output does not depend on timing
import kotlinx.coroutines.*

suspend fun compute(n: Int): Int = n * n

suspend fun squares(): List<Int> = coroutineScope {
    val a = async { compute(2) }
    val b = async { compute(3) }
    val c = async { compute(4) }
    listOf(a.await(), b.await(), c.await())
}

fun main() = runBlocking {
    println(squares())

    // coroutineScope returns only after all of its children: the counter is complete afterwards
    val done = Chan<Int>(3)
    coroutineScope {
        for (i in 1..3) launch { done.send(i) }
    }
    done.close()
    var sum = 0
    for (x in done) sum += x
    println("children done: $sum")

    // a child can launch children: the outer launch ends after the inner one
    val order = Chan<String>(4)
    coroutineScope {
        launch {
            launch { order.send("inner") }
            order.send("outer body")
        }
    }
    val seen = listOf(order.receive(), order.receive()).sorted()
    println(seen)

    // the result of the scope block is the value of coroutineScope
    val total = coroutineScope {
        val parts = listOf(1, 2, 3, 4).map { n -> async { compute(n) } }
        parts.awaitAll().sum()
    }
    println("total $total")

    // joinAll and Job state
    val jobs = mutableListOf<Job>()
    for (i in 1..3) jobs.add(launch { compute(i) })
    jobs.joinAll()
    println(jobs.map { it.isCompleted })
    println(jobs.map { it.isActive })
}
