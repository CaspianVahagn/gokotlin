import go.context.background
import gokotlin.concurrent.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.*

// P-99: the two concurrency tracks meet at the channel. A kotlinx Channel and a raw Go Chan are the same Go value (`asGo()` / `asChannel()` are the identity),
// so a coroutine can feed Go-native code and the other way round. Nothing here changes how coroutines are compiled.

fun main() = runBlocking<Unit> {
    // Kotlin track -> Go-native: a coroutine fills a Channel, a group of goroutines drains it as a plain Chan
    val squares = Channel<Int>(3)
    launch {
        for (i in 1..5) squares.send(i * i)
        squares.close()
    }
    val raw: Chan<Int> = squares.asGo()
    val total = AtomicLong()
    group {
        for (worker in 1..2) go { for (n in raw) total.add(n.toLong()) }
    }
    println("sum of squares: ${total.load()}")

    // Go-native -> Kotlin track: a goroutine feeds a raw Chan, a coroutine receives from it as a Channel
    val words = Chan<String>()
    go {
        for (w in listOf("go", "native", "meets", "coroutines")) words.send(w)
        words.close()
    }
    val received = words.asChannel()
    val seen = mutableListOf<String>()
    for (w in received) seen.add(w)
    println(seen.joinToString(" "))

    // a deadline of the Go-native track stops a wait in the Kotlin track
    val (ctx, cancel) = background().withTimeout(20.milliseconds)
    defer { cancel() }
    val never = Channel<Int>()
    select {
        onReceive(never.asGo()) { println("unexpected $it") }
        onDone(ctx) { println("deadline: the coroutine channel was empty") }
    }
}
