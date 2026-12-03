// `defer { }` in a try block runs at the end of the function, after the try and in reverse order (Q151)

fun work(fail: Boolean): String {
    defer { println("work: first deferred") }
    try {
        defer { println("work: deferred in try") }
        println("work: in try")
        if (fail) throw IllegalStateException("failed")
    } catch (e: IllegalStateException) {
        defer { println("work: deferred in catch") }
        println("work: caught " + e.message)
    } finally {
        println("work: finally")
    }
    defer { println("work: last deferred") }
    println("work: end of body")
    return "done"
}

fun inLoop() {
    for (i in 1..3) {
        try {
            defer { println("loop deferred " + i) }
            println("loop body " + i)
        } finally {
            println("loop finally " + i)
        }
    }
    println("loop end")
}

fun main() {
    println(work(false))
    println(work(true))
    inLoop()
}
