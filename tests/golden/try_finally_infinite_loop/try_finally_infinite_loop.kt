// P-234 (GK-079): a `try` whose body is a `while (true)` that only a `return` leaves cannot complete: the jump after the Go closure is
// unconditional, which also ends the Go function (no "missing return"); a loop that a `break` leaves still completes

// the GK-079 shape
fun f(n: Int): Int {
    var i = 0
    try {
        while (true) {
            if (i >= n) return i
            i++
        }
    } finally {
        println("fin")
    }
}

// `do { } while (true)`, the loop is the last statement of the try block
fun countdown(from: Int): String {
    var n = from
    try {
        println("start $from")
        do {
            if (n == 0) return "liftoff"
            n--
        } while (true)
    } finally {
        println("countdown done")
    }
}

// a catch that cannot complete either, no finally
fun firstNegative(xs: List<Int>): Int {
    var i = 0
    try {
        while (true) {
            if (i >= xs.size) throw IllegalStateException("no negative")
            if (xs[i] < 0) return xs[i]
            i++
        }
    } catch (e: IllegalStateException) {
        println("caught ${e.message}")
        return 0
    }
}

// a catch that completes: the function goes on after the try
fun firstEven(xs: List<Int>): Int {
    var i = 0
    try {
        while (true) {
            if (xs[i] % 2 == 0) return xs[i]
            i++
            if (i == xs.size) throw IllegalArgumentException("odd only")
        }
    } catch (e: IllegalArgumentException) {
        println("caught ${e.message}")
    }
    return -1
}

// a loop that `break` leaves completes: the code after the try runs
fun untilBreak(limit: Int): Int {
    var i = 0
    try {
        while (true) {
            if (i == limit) break
            i++
        }
    } finally {
        println("broke out at $i")
    }
    return i * 10
}

// the infinite loop leaves the function only by an exception: nothing to repeat after the closure
fun spin(limit: Int): Int {
    var i = 0
    try {
        while (true) {
            i++
            if (i > limit) throw IllegalStateException("spun $i times")
        }
    } finally {
        println("spin done")
    }
}

// a `break` of an outer loop from the infinite loop inside the try: the closure only ends by that jump
fun outerBreak(rows: List<List<Int>>): Int {
    var sum = 0
    outer@ for (row in rows) {
        var j = 0
        try {
            while (true) {
                if (j == row.size) continue@outer
                if (row[j] < 0) break@outer
                sum += row[j]
                j++
            }
        } finally {
            println("row done")
        }
    }
    return sum
}

// nested: the inner try cannot complete, so the outer one cannot either
fun nested(n: Int): Int {
    var i = 0
    try {
        try {
            while (true) {
                if (i == n) return i
                i++
            }
        } finally {
            println("inner")
        }
    } finally {
        println("outer")
    }
}

// `use { }` is a try/catch/finally of the stdlib: the `return` from the infinite loop in its block is the only way out, the do-once loop of the
// inlined block ends the Go function
class Res(val name: String) : Closeable {
    override fun close() { println("close $name") }
}

fun useUntil(r: Res, limit: Int): Int {
    var n = 0
    r.use {
        while (true) {
            n++
            if (n >= limit) return n
        }
    }
    return -1
}

// every branch returns: Go already sees the end of the function, nothing is added after the closure
fun sign(n: Int): String {
    try {
        when {
            n > 0 -> return "+"
            n < 0 -> return "-"
            else -> return "0"
        }
    } finally {
        println("sign done")
    }
}

// an exhaustive `when` over an enum or a sealed type whose branches all return: the try cannot complete, nothing is added after the closure
enum class Color { RED, GREEN }

sealed interface Shape
class Circle(val r: Int) : Shape
class Square(val s: Int) : Shape

fun byEnum(c: Color): Int {
    try {
        when (c) {
            Color.RED -> return 1
            Color.GREEN -> return 2
        }
    } finally {
        println("enum done")
    }
}

fun bySealed(s: Shape): Int {
    try {
        when (s) {
            is Circle -> return s.r
            is Square -> return s.s
        }
    } finally {
        println("sealed done")
    }
}

// without a try: the statement after the loop is unreachable (Kotlin warns), Go would report it, so it is not emitted
fun deadAfterLoop(n: Int): Int {
    var i = 0
    while (true) {
        if (i == n) return i
        i++
    }
    println("never")
}

fun main() {
    println(f(3))
    println(countdown(2))
    println(firstNegative(listOf(1, -2, 3)))
    println(firstNegative(listOf(1, 2)))
    println(firstEven(listOf(1, 4)))
    println(firstEven(listOf(1, 3)))
    println(untilBreak(4))
    try {
        spin(2)
    } catch (e: IllegalStateException) {
        println("caught ${e.message}")
    }
    println(outerBreak(listOf(listOf(1, 2), listOf(3, -1, 5), listOf(7))))
    println(nested(2))
    println(useUntil(Res("r"), 2))
    println(sign(-5))
    println(deadAfterLoop(1))
    println(byEnum(Color.GREEN))
    println(bySealed(Square(4)))
}
