// @Throws (P-39, ADR-0030 #5): the exported name is the (T, error) wrapper, the panicking body is unexported and what Kotlin code of the same package calls

class ParseException(message: String, val position: Int) : Exception(message)

@Throws(ParseException::class)
fun parseUser(s: String): Int {
    if (s.isEmpty()) throw ParseException("empty", 0)
    return s.length
}

@Throws(IllegalStateException::class)
fun verify(n: Int) {
    check(n > 0) { "not positive: $n" }
}

@Throws(ParseException::class)
fun String.loud(times: Int = 2): String {
    if (isEmpty()) throw ParseException("nothing to shout", 1)
    return uppercase().repeat(times)
}

@Throws
fun total(vararg parts: Int): Int {
    if (parts.size == 0) throw IllegalArgumentException("no parts")
    return parts.sum()
}

// no @Throws: it panics with its exception like any Kotlin function
fun plain(n: Int): Int = if (n < 0) throw IllegalStateException("negative") else n

class Counter(var n: Int) {
    @Throws(IllegalStateException::class)
    fun step(by: Int): Int {
        check(by > 0) { "step must be positive" }
        n += by
        return n
    }

    @Throws
    fun reset() {
        check(n != 0) { "already zero" }
        n = 0
    }
}

fun main() {
    println(parseUser("abc"))
    try {
        parseUser("")
    } catch (e: ParseException) {
        println("caught ${e.message} at ${e.position}")
    }
    verify(1)
    println("verified")
    println("hi".loud() + " " + "yo".loud(3))
    val c = Counter(1)
    println(c.step(2))
    c.reset()
    println(c.n)
    println(total(1, 2, 3))
    // the same package calls the bodies: the exception passes through like in any Kotlin function
    try {
        c.reset()
    } catch (e: IllegalStateException) {
        println("caught ${e.message}")
    }
    println(plain(5))
    val f = ::parseUser
    println(f("four"))
}
