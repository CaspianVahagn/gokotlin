// codegen papercuts (P-36): no bare trailing `return`, a `Nothing` block needs no type argument, a Unit branch of a `try` / `when` is never a value (Q255 Q257 Q258)
import kotlinx.coroutines.*

class Boom(message: String) : Exception(message)

// Q255: expression-bodied Unit functions
fun hello() = println("hello")

fun twice() = hello().also { hello() }

// Q257: a function that returns `Nothing`
fun fail(message: String): Nothing = throw Boom(message)

fun never(): Int {
    fail("never returns")
}

fun failing(flag: Boolean): Int {
    if (flag) fail("flag")
    return 1
}

// Q258: the Unit branch of a try / when / if is the last expression of a lambda that returns Any
fun asAny(block: () -> Any): Any = block()

fun branches(n: Int): Any = asAny {
    when (n) {
        0 -> println("zero")
        1 -> println("one")
        else -> n
    }
}

fun main() = runBlocking {
    hello()
    twice()
    println(failing(false))
    try {
        never()
    } catch (e: Boom) {
        println("never: ${e.message}")
    }
    try {
        failing(true)
    } catch (e: Boom) {
        println("caught ${e.message}")
    }

    // Q257: scope blocks that end in `throw`, no type argument
    try {
        coroutineScope {
            launch { delay(60_000) }
            throw Boom("from the scope")
        }
    } catch (e: Boom) {
        println("scope: ${e.message}")
    }
    try {
        withTimeout(1000) { throw Boom("from the timeout block") }
    } catch (e: Boom) {
        println("timeout: ${e.message}")
    }

    // Q258
    val r = asAny {
        try {
            println("in try")
        } catch (e: Boom) {
            println("never")
        }
    }
    println(r)
    println(branches(0))
    println(branches(2))
}
