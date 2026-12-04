package core

import go.strconv.atoi

// P-39: `@Throws` functions are `(T, error)` for a Go consumer; the others panic with their exception

class ParseError(message: String, val position: Int, cause: Throwable? = null) : Exception(message, cause)

@Throws(ParseError::class)
fun parseUser(s: String): Int {
    if (s.isEmpty()) throw ParseError("empty input", 0)
    try {
        return atoi(s)
    } catch (e: GoError) {
        throw ParseError("not a number: $s", 1, e)
    }
}

@Throws(IllegalStateException::class)
fun verify(n: Int) {
    check(n > 0) { "not positive: $n" }
}

// no @Throws: panics
fun risky(n: Int): Int {
    if (n < 0) throw IllegalStateException("negative")
    return n
}

class Account(var balance: Int) {
    @Throws(IllegalStateException::class)
    fun withdraw(n: Int): Int {
        check(n <= balance) { "insufficient funds" }
        balance -= n
        return balance
    }

    @Throws
    fun close() {
        check(balance == 0) { "balance left: $balance" }
    }
}

// the same Go package calls the panicking bodies directly
fun parseBoth(a: String, b: String): Int = parseUser(a) + parseUser(b)
