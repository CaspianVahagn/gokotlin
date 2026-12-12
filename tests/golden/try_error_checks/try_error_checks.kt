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

// not an error check (the closure with recover stays): two Go calls, a Kotlin call, a catch of another class, a finally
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
}
