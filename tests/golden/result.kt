class ParseError(m: String) : Exception(m)

// a chain of successes: map and fold reach the right branch
fun chain(): Int {
    val r = runCatching { 5 }.map { it * 2 }
    println("is success " + r.isSuccess)
    println("fold " + r.fold({ v -> "ok " + v }, { e -> "err " + e.message }))
    return r.getOrNull() ?: -1
}

// a failure skips map and keeps the exception object
fun failing(n: Int): Result<Int> {
    return runCatching {
        if (n < 0) throw ParseError("negative " + n)
        n * 10
    }
}

// getOrThrow rethrows the exception of the failure, the same object
fun rethrow(): Throwable? {
    val r = failing(-3)
    println("failure " + r.isFailure + " " + r.exceptionOrNull()?.message)
    try {
        r.getOrThrow()
    } catch (e: ParseError) {
        return e
    }
    return null
}

// runCatching around a division: the ArithmeticException of the runtime becomes the failure
fun divide(d: Int): Result<Int> = runCatching { 10 / d }

fun main() {
    println(chain())
    println(failing(4).getOrNull())
    println(failing(-1).getOrNull())
    println(failing(-2).getOrElse { e -> -100 })
    println(failing(2).getOrDefault(-1))
    println(failing(-2).getOrDefault(-1))
    val e1 = rethrow()
    println("rethrown " + e1?.message)
    val z = 0
    val d = divide(z)
    println("divide " + d.isFailure + " " + d.exceptionOrNull()?.message)
    println(divide(5))
    println(divide(z).recover { e -> 99 }.getOrNull())
    failing(-4).onSuccess { v -> println("never " + v) }.onFailure { e -> println("failed " + e.message) }
    println(Result.success(3).mapCatching { v -> 12 / (v - 3) }.isFailure)
    val bad = IllegalStateException("bad")
    println(Result.failure<Int>(bad).exceptionOrNull()?.message)
    println(runCatching { "text" }.map { it.length }.getOrThrow())
}
