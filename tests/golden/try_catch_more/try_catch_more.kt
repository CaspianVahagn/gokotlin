class Boom(m: String) : RuntimeException(m)

fun fail(n: Int): Int {
    if (n % 2 == 1) throw Boom("odd " + n)
    return n
}

// the value of a try is used in an argument and as the result of a function
fun parse(n: Int): String = try {
    "ok " + fail(n)
} catch (e: Boom) {
    "bad " + e.message
}

fun show(n: Int) {
    println(try { fail(n) } catch (e: Boom) { -1 })
}

// Unit function: a bare return from the try
fun early(n: Int) {
    try {
        if (n > 0) return
        println("no early return")
    } finally {
        println("early finally")
    }
    println("after")
}

// a try inside a lambda and inside an inlined lambda
fun inLambdas(): Int {
    val f = { n: Int ->
        try {
            fail(n)
        } catch (e: Boom) {
            0
        }
    }
    var sum = f(2) + f(3)
    repeat(3) { i ->
        sum += try { fail(i) } catch (e: Boom) { 100 }
    }
    return sum
}

inline fun guarded(n: Int, block: (Int) -> Int): Int {
    try {
        return block(n)
    } catch (e: Boom) {
        return -n
    }
}

// a break that crosses two try closures
fun twoLevels() {
    var i = 0
    while (i < 10) {
        i++
        try {
            try {
                if (i == 3) break
                if (i == 1) continue
                println("inner " + i)
            } finally {
                println("inner finally " + i)
            }
        } finally {
            println("outer finally " + i)
        }
    }
    println("stopped at " + i)
}

// a catch parameter that no clause reads, and different names in the clauses
fun names(n: Int): String {
    try {
        fail(n)
    } catch (a: Boom) {
        return "boom " + a.message
    } catch (b: Exception) {
        return "other"
    }
    try {
        fail(n + 1)
    } catch (c: Boom) {
        return "second"
    }
    return "none"
}

// a second clause for a type that an earlier clause has never runs (and is not generated)
fun duplicates(n: Int): String {
    try {
        fail(n)
    } catch (e: Boom) {
        return "first " + e.message
    } catch (e: Boom) {
        return "second"
    } catch (e: RuntimeException) {
        return "runtime"
    } catch (e: RuntimeException) {
        return "runtime again"
    }
    return "none"
}

fun <T> attempt(value: T, n: Int): T {
    try {
        fail(n)
        return value
    } catch (e: Boom) {
        return value
    }
}

fun main() {
    println(parse(2))
    println(parse(3))
    show(4)
    show(5)
    early(1)
    early(0)
    println(inLambdas())
    println(guarded(3) { fail(it) })
    println(guarded(4) { fail(it) + 1 })
    twoLevels()
    println(names(1))
    println(names(2))
    println(duplicates(1))
    println(duplicates(2))
    println(attempt("v", 1))
    println(attempt(7, 2))
}
