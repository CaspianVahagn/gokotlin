class AppEx(m: String) : Exception(m)

open class BaseEx(m: String) : RuntimeException(m)
class SubEx(m: String) : BaseEx(m)

fun risky(n: Int): Int {
    if (n == 0) throw IllegalStateException("zero")
    if (n < 0) throw AppEx("negative")
    if (n > 100) throw SubEx("big")
    return n * 2
}

// catch clauses are tried in order; the first that matches wins
fun order(n: Int) {
    try {
        println("risky " + risky(n))
    } catch (e: IllegalStateException) {
        println("ISE " + e.message)
    } catch (e: RuntimeException) {
        println("RTE " + e.message)
    } catch (e: Exception) {
        println("EX " + e.message)
    }
}

// a try that is an expression
fun safe(n: Int): Int {
    val x = try {
        risky(n)
    } catch (e: IllegalStateException) {
        -1
    } catch (e: AppEx) {
        -2
    }
    return x
}

// finally runs on a normal exit, an exception and a return
fun withFinally(n: Int): Int {
    try {
        if (n == 1) return 10
        println("body " + n)
        if (n == 2) throw IllegalArgumentException("two")
    } catch (e: IllegalArgumentException) {
        println("caught " + e.message)
        return 20
    } finally {
        println("finally " + n)
    }
    return 30
}

// no catch clause matches: the exception goes on to the outer try, still the same object
fun rethrow(): Throwable? {
    var seen: Throwable? = null
    try {
        try {
            throw AppEx("inner")
        } catch (e: IllegalStateException) {
            println("not here")
        } finally {
            println("inner finally")
        }
    } catch (e: Exception) {
        seen = e
    }
    return seen
}

// an exception thrown in a catch replaces the one in flight; one thrown in finally replaces both
fun replaced() {
    try {
        try {
            throw IllegalStateException("first")
        } catch (e: IllegalStateException) {
            println("caught " + e.message)
            if (e.message == "first") throw IllegalArgumentException("second")
        }
    } catch (e: Exception) {
        println("got " + e.message)
    }
    try {
        try {
            throw IllegalStateException("first")
        } finally {
            println("cleanup")
            if (true) throw IllegalArgumentException("third")
        }
    } catch (e: Exception) {
        println("got " + e.message)
    }
}

// a try that never completes ends the function
fun alwaysThrows(): Int {
    try {
        throw AppEx("one")
    } catch (e: AppEx) {
        throw IllegalStateException("two")
    }
}

// break and continue out of a try, finally still runs
fun loops() {
    for (i in 1..5) {
        try {
            if (i == 2) continue
            if (i == 4) break
            println("i " + i)
        } finally {
            println("end " + i)
        }
    }
    var k = 0
    outer@ while (true) {
        for (j in 1..3) {
            try {
                k++
                if (j == 2) continue@outer
                if (k > 4) break@outer
            } catch (e: Exception) {
                println("never")
            }
        }
    }
    println("k " + k)
}

// both a return and a break leave the same try
fun leaving(n: Int): String {
    for (i in 0..3) {
        try {
            if (i == n) return "return " + i
            if (i == 2) break
        } finally {
            println("f" + i)
        }
    }
    return "after"
}

// a try that always returns ends the function
fun alwaysReturns(n: Int): Int {
    try {
        return risky(n)
    } catch (e: Exception) {
        return -1
    }
}

fun nested(n: Int): String {
    try {
        try {
            if (n == 1) throw AppEx("a")
            if (n == 2) return "inner return"
        } finally {
            println("nested finally")
        }
        return "end of outer"
    } catch (e: AppEx) {
        return "caught " + e.message
    }
}

fun nullPointer(s: String?): String =
    try {
        "len " + s!!.length
    } catch (e: NullPointerException) {
        "npe"
    }

fun cast(a: Any): String =
    try {
        (a as String)
    } catch (e: ClassCastException) {
        "cce"
    }

fun main() {
    order(1)
    order(0)
    order(-1)
    order(500)
    println(safe(4))
    println(safe(0))
    println(safe(-3))
    println(withFinally(1))
    println(withFinally(2))
    println(withFinally(3))
    val t = rethrow()
    println(t?.message)
    replaced()
    try {
        alwaysThrows()
    } catch (e: IllegalStateException) {
        println("alwaysThrows " + e.message)
    }
    loops()
    println(leaving(1))
    println(leaving(9))
    println(alwaysReturns(3))
    println(alwaysReturns(0))
    println(nested(0))
    println(nested(1))
    println(nested(2))
    println(nullPointer(null))
    println(nullPointer("abc"))
    println(cast(5))
    println(cast("x"))
    try {
        Color.valueOf("NOPE")
    } catch (e: IllegalArgumentException) {
        println(e.message)
    }
    try {
        throw Throwable("plain")
    } catch (e: Throwable) {
        println(e)
    }
}

enum class Color { RED, GREEN }
