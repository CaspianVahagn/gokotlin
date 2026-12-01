// a value class whose init validates its property: a failing require throws from the constructor
value class Port(val n: Int) {
    init {
        require(n > 0) { "port must be positive: " + n }
    }

    fun next(): Int = n + 1
}

// the constructor runs the init; the exception is caught at the call site and the object is never built
fun tryPort(n: Int) {
    try {
        val p = Port(n)
        println("port " + p.n + " next " + p.next())
    } catch (e: IllegalArgumentException) {
        println("rejected: " + e.message)
    }
}

fun main() {
    tryPort(80)
    tryPort(-1)
    tryPort(0)
    println("done")
}
