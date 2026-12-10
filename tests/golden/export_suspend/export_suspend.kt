// `suspend` seen from Go (P-42, ADR-0030 #6): the function is `F(ctx, ...)`; with @Throws it is `(T, error)` and a cancelled ctx is ctx.Err(); the body is what Kotlin code of the same package calls
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

class FetchException(message: String) : Exception(message)

@Throws(FetchException::class)
suspend fun fetch(n: Int): Int {
    delay(1)
    if (n < 0) throw FetchException("negative")
    return n * 2
}

@Throws
suspend fun pause(ms: Long) {
    delay(ms)
}

// no @Throws: it panics like any function
suspend fun plain(n: Int): Int {
    delay(1)
    return n
}

interface Source {
    suspend fun next(): Int
}

class Counter(var n: Int) : Source {
    override suspend fun next(): Int {
        delay(1)
        return ++n
    }

    @Throws
    suspend fun add(by: Int): Int {
        delay(1)
        n += by
        return n
    }
}

suspend fun String.shout(): String = uppercase() + "!"

suspend fun twice(f: suspend (Int) -> Int, n: Int): Int = f(f(n))

fun main() = runBlocking {
    println(fetch(4))
    try {
        fetch(-1)
    } catch (e: FetchException) {
        println("caught ${e.message}")
    }
    pause(1)
    println(plain(3))
    val c = Counter(1)
    println(c.add(2))
    println(c.next())
    println("hi".shout())
    println(twice({ it + 3 }, 1))
    // the job signals that its body runs before it is cancelled: a job cancelled before it starts never runs its body (P-185)
    val started = Channel<Unit>()
    val job = launch {
        try {
            started.send(Unit)
            pause(60_000)
        } catch (e: CancellationException) {
            println("cancelled")
            throw e
        }
    }
    started.receive()
    job.cancelAndJoin()
    println("done")
}
