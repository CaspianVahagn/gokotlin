// defer { } runs at the end of the function, in LIFO order (S5-05)
fun lifo() {
    defer { println("defer 1, registered first") }
    defer { println("defer 2") }
    println("body")
}

// the lambda reads the variable when the deferred block runs, not when it is registered
fun capture() {
    var n = 1
    defer { println("deferred sees " + n) }
    n = 2
    println("body sees " + n)
}

// one defer per iteration: each captures its own i
fun inLoop() {
    for (i in 0..2) {
        defer { println("loop defer " + i) }
    }
    println("loop body done")
}

// a deferred block runs while a panic goes up; the catch in the caller sees the exception
fun risky() {
    defer { println("cleanup during panic") }
    throw IllegalStateException("boom")
}

fun main() {
    lifo()
    capture()
    inLoop()
    try {
        risky()
    } catch (e: IllegalStateException) {
        println("caught " + e.message)
    }
}
