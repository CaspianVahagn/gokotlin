package core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

// P-42 (ADR-0030 #6): a `suspend` function is `F(ctx context.Context, ...)` for a Go caller. With `@Throws` the Go function is `(T, error)` and a cancelled ctx is
// `ctx.Err()`; without it the cancellation panics with the CancellationException like any exception.

class FetchError(message: String) : Exception(message)

@Throws(FetchError::class)
suspend fun fetch(n: Int): Int {
    delay(5)
    if (n < 0) throw FetchError("negative: $n")
    return n * 2
}

// only a cancelled ctx ends it
@Throws
suspend fun slowFetch(n: Int): Int {
    delay(60_000)
    return n
}

@Throws
suspend fun pause(ms: Long) {
    delay(ms)
}

// a CancellationException of its own while ctx is live (the timeout is the function's, not the caller's)
@Throws
suspend fun timedOut(): Int = withTimeout(20) {
    delay(60_000)
    1
}

// P-139: the body ends with a CancellationException of its own (a cancelled inner job): context.Canceled for errors.Is, the CancellationException as the cause
@Throws
suspend fun selfCancelled(): Int {
    delay(1)
    throw CancellationException("gave up")
}

// P-139: a generic suspend function with @Throws
@Throws
suspend fun <T> later(x: T): T {
    delay(1)
    return x
}

// no @Throws: panics
suspend fun plainFetch(n: Int): Int {
    delay(60_000)
    return n
}

suspend fun String.shout(): String {
    delay(1)
    return uppercase() + "!"
}

// a suspend method of Go: implemented by a Go type, called from Kotlin with the context of the caller
interface Source {
    suspend fun fetch(n: Int): Int
}

class Client(val source: Source) {
    suspend fun load(n: Int): Int = source.fetch(n) + 1

    @Throws
    suspend fun loadSafe(n: Int): Int = source.fetch(n) + 1
}

// a suspend function value written in Go as `func(ctx context.Context, x int) int`
suspend fun twice(f: suspend (Int) -> Int, n: Int): Int = f(f(n))

class Counter(var n: Int) {
    @Throws
    suspend fun add(by: Int): Int {
        delay(1)
        n += by
        return n
    }
}

// the same Go package and another one call the wrappers' bodies / wrappers
suspend fun total(a: Int, b: Int): Int = fetch(a) + fetch(b)

// A CoroutineScope in a public signature is a `*rt.Scope`: a Go caller gets one only inside rt.CoroutineScope / rt.RunBlocking, so the coroutine cannot outlive its ctx
fun CoroutineScope.ticker(times: Int, onTick: (Int) -> Unit): Job = launch {
    for (i in 1..times) {
        delay(1)
        onTick(i)
    }
}
