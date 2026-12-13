import go.os.*
import go.strconv.*

// P-246: a try whose body can throw only through the error of one Go call is Go's own error check, `x, err := f(); if err != nil { ... }`

// the value of a try expression is declared by the call itself
fun parseOr(s: String, fallback: Int): Int {
    val n = try {
        atoi(s)
    } catch (e: Exception) {
        fallback
    }
    return n
}

// a catch that cannot complete: the rest of the body follows the check
fun describe(s: String): String {
    var text = ""
    try {
        val n = atoi(s)
        val twice = n * 2
        text = "parsed " + n + ", twice " + twice
    } catch (e: GoError) {
        return "not a number: " + e.message
    }
    return text
}

// a catch that completes: the rest of the body is in the `else` of the check
fun report(s: String) {
    var text = "?"
    try {
        val n = atoi(s)
        text = "number " + n
    } catch (e: Exception) {
        println("no number in '" + s + "'")
    }
    println("reported " + s + ": " + text)
}

// a Go call whose only result is the error; the binding is not read
fun enter(dir: String): Boolean {
    var ok = true
    try {
        chdir(dir)
    } catch (e: Exception) {
        ok = false
    }
    return ok
}

// catch (e: Throwable) catches every error: nothing to check besides err
fun silent(s: String): Int {
    var n = -1
    try {
        n = atoi(s)
    } catch (e: Throwable) {
    }
    return n
}

// a value result that is not used
fun valid(s: String): Boolean {
    try {
        parseInt(s, 16, 64)
    } catch (e: Exception) {
        return false
    }
    return true
}

// jumps out of the catch are the loop's own `continue` / `break`
fun sum(xs: List<String>): Int {
    var total = 0
    for (x in xs) {
        val n = try {
            atoi(x)
        } catch (e: Exception) {
            if (x == "stop") break
            continue
        }
        total += n
    }
    return total
}

// statements before the call run first; they cannot throw
fun prefixed(s: String): String {
    var steps = 0
    try {
        steps = 1
        val n = atoi(s)
        steps = n
    } catch (e: Exception) {
        return "failed after " + steps
    }
    return "steps " + steps
}

// a local of the same name after the try: the check keeps the body's `x` in the scope of its `if`
fun shadowed(s: String): Int {
    var seen = 0
    try {
        val x = atoi(s)
        seen = x
    } catch (e: Exception) {
        return -1
    }
    val x = 100 + seen
    return x
}

// a Kotlin call in the body may throw too: not an error check
fun printed(s: String) {
    try {
        val n = atoi(s)
        println("n " + n)
    } catch (e: Exception) {
        println("no n")
    }
    println("printed " + s)
}

// a local `err` of the program: the error variable is another one
fun named(s: String): String {
    val err = "mine"
    val n = try { atoi(s) } catch (e: Exception) { 0 }
    return err + " " + n
}

// the exception keeps the line of the Go call in its stack
fun traced(s: String): String {
    try {
        atoi(s)
    } catch (e: GoError) {
        return e.stackTraceToString().lines()[1].trim().substringAfterLast("/")
    }
    return "no trace"
}

// two Go calls: one check per call since P-272; not an error check (the closure with recover stays): a Kotlin call, a catch of another class, a finally
fun twoCalls(a: String, b: String): Int {
    try {
        val x = atoi(a)
        val y = atoi(b)
        return x + y
    } catch (e: Exception) {
        return -1
    }
}

fun helper(s: String): Int = s.length

fun kotlinCall(s: String): Int {
    try {
        val n = atoi(s)
        return n + helper(s)
    } catch (e: Exception) {
        return -2
    }
}

fun otherClass(s: String): Int {
    try {
        return atoi(s)
    } catch (e: IllegalStateException) {
        return -3
    }
}

fun withFinally(s: String): Int {
    var n = 0
    try {
        n = atoi(s)
    } catch (e: Exception) {
        n = -4
    } finally {
        println("finally " + s)
    }
    return n
}

// an integer division can throw ArithmeticException, which the catch must still see
fun divided(s: String, d: Int): Int {
    try {
        val n = atoi(s)
        return n / d
    } catch (e: Exception) {
        return -5
    }
}

fun main() {
    println(parseOr("12", 0))
    println(parseOr("x", 7))
    println(describe("21"))
    println(describe("abc"))
    report("5")
    report("five")
    println(enter("."))
    println(enter("/nonexistent/dir"))
    println(silent("9"))
    println(silent("nine"))
    println(valid("ff"))
    println(valid("zz"))
    println(sum(listOf("1", "x", "2", "stop", "100")))
    println(prefixed("3"))
    println(prefixed("q"))
    println(shadowed("4"))
    println(shadowed("w"))
    printed("1")
    printed("one")
    println(named("8"))
    println(named("e"))
    println(traced("bad"))
    println(twoCalls("1", "2"))
    println(twoCalls("1", "b"))
    println(kotlinCall("10"))
    println(kotlinCall("ten"))
    println(otherClass("3"))
    try {
        otherClass("three")
    } catch (e: GoError) {
        println("passed through: " + e.message)
    }
    println(withFinally("6"))
    println(withFinally("six"))
    println(divided("10", 2))
    println(divided("10", 0))
    println(sumThree("1", "2", "3"))
    println(sumThree("1", "x", "3"))
    println(sumThree("1", "2", "z"))
    pair("4", "5")
    pair("4", "f")
    println(digits("21", "7"))
    println(digits("21", "seven"))
    println(digits("x", "7"))
    println(sumPairs(listOf("1", "q", "2", "stop", "3")))
    println(unsafeBetween("2", "3"))
    println(unsafeBetween("2", "c"))
    println(bigCatch("3", "4"))
    println(bigCatch("3", "d"))
    println(loopInCatch("9", "4"))
    println(loopInCatch("9", "y"))
    println(shadowedTwo("5", "6"))
    println(shadowedTwo("q", "6"))
    println(sameNames("2", "3"))
    println(sameNames("2", "q"))
}

// P-272: several Go calls, safe statements between them: each call is checked where it is, with its own copy of the catch
fun sumThree(a: String, b: String, c: String): String {
    var steps = 0
    try {
        val x = atoi(a)
        steps = 1
        val y = atoi(b)
        steps = 2
        val z = atoi(c)
        return "sum " + (x + y + z)
    } catch (e: GoError) {
        return "failed after " + steps + ": " + e.message
    }
}

// a catch that completes: the rest after a call is the `else` of its check, the next check an `else if`
fun pair(a: String, b: String) {
    var text = "?"
    try {
        val x = atoi(a)
        val y = atoi(b)
        text = "pair " + x + "," + y
    } catch (e: Exception) {
        println("no pair in '" + a + "' '" + b + "'")
    }
    println("pair " + text)
}

// the value of a try expression, a call whose value is not used
fun digits(a: String, b: String): Int {
    val n = try {
        val first = atoi(a)
        parseInt(b, 10, 64)
        first * 2
    } catch (e: Exception) {
        -1
    }
    return n
}

// a `break` and a `continue` in the catch stay the loop's own jumps in every copy
fun sumPairs(xs: List<String>): Int {
    var total = 0
    for (x in xs) {
        try {
            val a = atoi(x)
            val b = atoi(x + "0")
            total += a + b
        } catch (e: Exception) {
            if (x == "stop") break
            continue
        }
    }
    return total
}

// not checked call by call (the closure stays): a Kotlin call between the Go calls may throw
fun unsafeBetween(a: String, b: String): Int {
    try {
        val x = atoi(a)
        println("first " + x)
        val y = atoi(b)
        return x + y
    } catch (e: Exception) {
        return -6
    }
}

// a catch too long to copy
fun bigCatch(a: String, b: String): Int {
    try {
        val x = atoi(a)
        val y = atoi(b)
        return x * y
    } catch (e: Exception) {
        println("bad input")
        println("a=" + a)
        println("b=" + b)
        println("product unknown")
        return -7
    }
}

// a loop in the catch (its Go label would be declared twice)
fun loopInCatch(a: String, b: String): Int {
    try {
        val x = atoi(a)
        val y = atoi(b)
        return x - y
    } catch (e: Exception) {
        var i = 0
        while (i < 2) i++
        return -8 - i
    }
}

// a declaration of the body that hides a local the catch reads: a later copy of the catch would see it
@Suppress("NAME_SHADOWING")
fun shadowedTwo(a: String, b: String): Int {
    val x = 1
    try {
        val x = atoi(a)
        val y = atoi(b)
        return x + y
    } catch (e: Exception) {
        return x
    }
}

// the same names in two checks of one function: each body keeps its `x` and `y` in the scope of its checks
fun sameNames(a: String, b: String): Int {
    var total = 0
    try {
        val x = atoi(a)
        val y = atoi(b)
        total = x + y
    } catch (e: Exception) {
        total = -1
    }
    try {
        val x = atoi(b)
        val y = atoi(a)
        total += x * y
    } catch (e: Exception) {
        total -= 1
    }
    return total
}
