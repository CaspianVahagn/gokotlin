class Boom(m: String) : RuntimeException(m)

fun pick(l: List<Int>, n: Int): Int {
    return l[n]
}

fun helper(n: Int): Int {
    if (n > 2) throw Boom("too big")
    return n
}

fun divide(a: Int, b: Int): Int {
    return a / b
}

// the trace is printed without its file path: `at main.Pick (panic_trace_order.kt:6)`
fun show(e: Exception) {
    for (line in e.stackTraceToString().lines()) {
        if (line.startsWith("\tat ")) println(line.substringBefore("(") + "(" + line.substringAfterLast("/")) else println(line)
    }
}

fun main() {
    // a Go runtime panic caught by a try: the panic site first, `main` once
    try {
        pick(listOf(1, 2), 5)
    } catch (e: Exception) {
        show(e)
    }
    // a Kotlin throw in a helper inside a try: unchanged
    try {
        helper(9)
    } catch (e: Exception) {
        show(e)
    }
    // another converted panic (a nil dereference is not reachable from Kotlin, it is a case of rt/throwable_test.go)
    try {
        println(divide(1, helper(0)))
    } catch (e: Exception) {
        show(e)
    }
}
