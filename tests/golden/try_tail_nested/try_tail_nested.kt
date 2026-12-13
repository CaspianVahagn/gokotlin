// P-248: a `try` at the end of the body of a tail `try` (or of a `try` closure) is deferred after the outer handlers: its handlers run first, the outer
// handler sees what the inner one lets through or throws. Negatives keep the inner closure.

class Failure(m: String) : Exception(m)

fun risky(n: Int): Int {
    if (n < 0) throw Failure("negative " + n)
    if (n == 0) throw IllegalStateException("zero")
    return 100 / n
}

// the value of the inner `try` is the value of the outer one (stored into the outer temporary)
fun valued(n: Int): Int = try {
    try {
        risky(n)
    } catch (e: Failure) {
        if (n == -2) throw IllegalStateException("rethrown " + e.message)
        -1
    }
} catch (e: IllegalStateException) {
    println("outer caught " + e.message)
    -2
}

// finally blocks at both levels: inner catch, inner finally, outer catch, outer finally
fun ordered(n: Int): String {
    try {
        println("outer body " + n)
        try {
            println("inner body " + n)
            return "value " + risky(n)
        } catch (e: Failure) {
            println("inner catch")
            throw IllegalStateException("from inner")
        } finally {
            println("inner finally")
        }
    } catch (e: IllegalStateException) {
        println("outer catch " + e.message)
        return "caught"
    } finally {
        println("outer finally")
    }
}

// three levels
fun deep(n: Int) {
    try {
        try {
            try {
                println("deep " + risky(n))
            } finally {
                println("level 3 finally")
            }
        } catch (e: Failure) {
            println("level 2 caught " + e.message)
        }
    } catch (e: Exception) {
        println("level 1 caught " + e.message)
    }
}

// the same name in the outer and the inner body: the inner body keeps a block of its own
fun shadowed(n: Int): Int {
    try {
        val x = n + 1
        println("outer x " + x)
        try {
            val x = risky(n)
            return x
        } catch (e: Failure) {
            return -x
        }
    } catch (e: IllegalStateException) {
        return 0
    }
}

// in a `try` closure (the function goes on after it): the inner `try` is deferred by the closure
fun inClosure(n: Int): String {
    var text = "none"
    try {
        println("closure body " + n)
        try {
            text = "value " + risky(n)
        } catch (e: Failure) {
            text = "inner " + e.message
        } finally {
            println("closure inner finally")
        }
    } catch (e: IllegalStateException) {
        text = "outer " + e.message
    }
    println("after " + text)
    return text
}

// not at the end (the inner closure stays): a statement follows the inner `try`
fun notLast(n: Int) {
    try {
        try {
            println("got " + risky(n))
        } catch (e: Failure) {
            println("not last caught")
        }
        println("after the inner try")
    } catch (e: IllegalStateException) {
        println("not last outer " + e.message)
    }
}

// in a closure, a `return` inside the inner `try` jumps out of it: the inner closure stays
fun jumps(n: Int): Int {
    var r = 0
    try {
        try {
            if (n > 5) return 99
            r = risky(n)
        } catch (e: Failure) {
            r = -1
        }
    } catch (e: IllegalStateException) {
        r = -2
    }
    println("jumps " + r)
    return r
}

// a loop body is no function: a `try` at its end keeps its closure; a `break` in the inner `try` of a closure keeps the inner closure too
fun looped(xs: List<Int>): Int {
    var sum = 0
    for (x in xs) {
        try {
            try {
                if (x == 7) break
                sum += risky(x)
            } catch (e: Failure) {
                sum += 1000
            }
        } catch (e: IllegalStateException) {
            sum += 10000
        }
    }
    return sum
}

fun main() {
    println(valued(4))
    println(valued(-1))
    println(valued(-2))
    println(valued(0))
    println(ordered(5))
    println(ordered(-5))
    println(ordered(0))
    deep(2)
    deep(-2)
    deep(0)
    println(shadowed(4))
    println(shadowed(-4))
    println(shadowed(0))
    inClosure(2)
    inClosure(-2)
    inClosure(0)
    notLast(1)
    notLast(-1)
    notLast(0)
    jumps(10)
    jumps(-1)
    jumps(0)
    jumps(4)
    println(looped(listOf(1, -1, 0, 7, 2)))
}
