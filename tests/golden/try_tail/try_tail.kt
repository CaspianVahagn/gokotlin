// P-246: a try that ends a function is deferred by the function itself: no closure called at once, the catch handler sets the named result

class Failure(m: String) : Exception(m)

fun risky(n: Int): Int {
    if (n < 0) throw Failure("negative " + n)
    if (n == 0) throw IllegalStateException("zero")
    return 100 / n
}

// the value of the try is the function's result
fun safe(n: Int): Int = try {
    risky(n)
} catch (e: Failure) {
    -1
}

// returns in the body and in a catch; a catch clause per class
fun classify(n: Int): String {
    try {
        val r = risky(n)
        if (r > 50) return "big " + r
        return "small " + r
    } catch (e: Failure) {
        if (n == -1) return "minus one"
        return "failure: " + e.message
    } catch (e: IllegalStateException) {
        return "state: " + e.message
    }
}

// a function without a result: the catch completes
fun log(n: Int) {
    println("log " + n)
    try {
        println("got " + risky(n))
    } catch (e: Exception) {
        println("caught " + e.message)
    }
}

// catch, then finally; the finally runs last on every way out
fun ordered(n: Int): Int {
    try {
        println("body " + n)
        return risky(n)
    } catch (e: Failure) {
        println("catch " + n)
        return -1
    } finally {
        println("finally " + n)
    }
}

// a catch that throws another exception: no named result is needed
fun wrapped(n: Int): Int {
    try {
        return risky(n)
    } catch (e: IllegalStateException) {
        throw Failure("wrapped " + e.message)
    }
}

// try / finally that ends a function is a plain defer
class Counter {
    var locked = false
    var n = 0

    fun lock() { locked = true }
    fun unlock() { locked = false; println("unlocked at " + n) }

    fun next(): Int {
        lock()
        try {
            n++
            return n
        } finally {
            unlock()
        }
    }

    fun reset() {
        lock()
        try {
            n = 0
            println("reset, locked " + locked)
        } finally {
            unlock()
        }
    }
}

// the body throws: the finally still runs, the exception goes on to the caller
fun cleanup(n: Int): Int {
    try {
        return risky(n)
    } finally {
        println("cleanup " + n)
    }
}

// a local called `result`: the named result is another one
fun shadow(n: Int): Int {
    val result = n * 3
    try {
        return risky(result)
    } catch (e: Exception) {
        return result
    }
}

// a lambda that ends with a try
fun parser(prefix: String): (Int) -> String = { n ->
    try {
        prefix + risky(n)
    } catch (e: Exception) {
        "lambda caught " + e.message
    }
}

// the try ends the function and a nested try is inside it
fun nested(n: Int): String {
    try {
        try {
            return "inner " + risky(n)
        } catch (e: Failure) {
            if (n == -2) throw IllegalStateException("from inner catch")
            return "inner caught"
        }
    } catch (e: IllegalStateException) {
        return "outer caught " + e.message
    }
}

// the value of the try is a `when`: a `return` per branch, no `else` after them
fun pick(n: Int): String = try {
    if (n > 5) "big " + risky(n)
    else if (n > 0) "small " + risky(n)
    else "none"
} catch (e: Exception) {
    "caught"
}

// a name of the body that the function has outside the try too: the body keeps a block of its own
fun again(n: Int): Int {
    val x = n + 1
    println("x " + x)
    try {
        val x = risky(n)
        return x
    } catch (e: Exception) {
        return -x
    }
}

// not at the end (the closure stays): a statement follows the try
fun notLast(n: Int): Int {
    var r = 0
    try {
        r = risky(n)
    } catch (e: Exception) {
        r = -9
    }
    println("after " + r)
    return r
}

// a return in the finally cancels the exception: the closure stays (Q134)
fun cancels(n: Int): Int {
    try {
        return risky(n)
    } finally {
        if (n == 0) return 0
    }
}

fun main() {
    println(safe(4))
    println(safe(-3))
    println(classify(1))
    println(classify(5))
    println(classify(-1))
    println(classify(-7))
    println(classify(0))
    log(10)
    log(0)
    println(ordered(2))
    println(ordered(-2))
    println(wrapped(20))
    try {
        wrapped(0)
    } catch (e: Failure) {
        println("caller: " + e.message)
    }
    val c = Counter()
    println(c.next())
    println(c.next())
    c.reset()
    println(cleanup(50))
    try {
        cleanup(-50)
    } catch (e: Failure) {
        println("caller: " + e.message)
    }
    println(shadow(10))
    println(shadow(0))
    val parse = parser("parsed ")
    println(parse(25))
    println(parse(-25))
    println(nested(1))
    println(nested(-1))
    println(nested(-2))
    println(nested(0))
    println(pick(10))
    println(pick(2))
    println(pick(0))
    println(again(4))
    println(again(0))
    println(notLast(5))
    println(notLast(0))
    println(cancels(0))
    println(cancels(10))
}
