class Boom(m: String) : RuntimeException(m)

// three levels: the throw is in level3, its callers are level2 and level1
fun level3(n: Int): Int {
    if (n > 2) throw Boom("too deep " + n)
    return n
}

fun level2(n: Int): Int = level3(n + 1)

fun level1(n: Int): Int = level2(n + 1)

// a try that ends a function has no closure (P-246); one that does not shows its closure frame as the enclosing function
fun guarded(): Int {
    try {
        return level1(4)
    } catch (e: Exception) {
        println("caught " + e.message)
        return -1
    }
}

// the trace of a cause follows the exception as `Caused by:`; the constructor frames are not in it
fun wrapped() {
    val inner = Boom("inner")
    val outer = RuntimeException("outer", inner)
    val text = outer.stackTraceToString()
    println(text.contains("\nCaused by: Boom: inner"))
    println(text.contains("main.Wrapped (") && text.contains("stacktrace.kt:26)"))
    println(text.contains("stacktrace.kt:25)"))
    println(text.contains("NewBoom"))
}

// nothing catches it here: the exception goes on, with its stack from level3
fun rethrowing(): Int {
    try {
        return level1(1)
    } catch (e: Boom) {
        throw e
    }
}

fun main() {
    println(guarded())
    println(level1(0))
    wrapped()
    println(rethrowing())
}
