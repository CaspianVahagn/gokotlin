// a resource that logs its close, and fails to close when asked
class Res(val name: String, val failOnClose: Boolean) : Closeable {
    override fun close() {
        println("close " + name)
        if (failOnClose) throw IllegalStateException("close failed: " + name)
    }
}

// the result of the block is the result of use; the resource is closed once, after the block
fun normal(): Int {
    val n = Res("a", false).use { r ->
        println("using " + r.name)
        7
    }
    return n
}

// the body throws and the close is fine: the body exception goes on, the resource is closed
fun bodyFails() {
    try {
        Res("b", false).use { r ->
            if (r.name == "b") throw IllegalArgumentException("body")
        }
    } catch (e: IllegalArgumentException) {
        println("caught " + e.message + " suppressed " + e.suppressed.size)
    }
}

// the body throws and the close throws too: the close failure is suppressed onto the body exception
fun bothFail() {
    try {
        Res("c", true).use { r ->
            if (r.name == "c") throw IllegalArgumentException("body2")
        }
    } catch (e: IllegalArgumentException) {
        println("caught " + e.message + " suppressed " + e.suppressed.size)
        println("suppressed " + e.suppressed[0].message)
    }
}

// the body succeeds and the close throws: the close failure is the exception that goes on
fun closeFails() {
    try {
        Res("d", true).use { println("ok d") }
    } catch (e: IllegalStateException) {
        println("caught " + e.message + " suppressed " + e.suppressed.size)
    }
}

// return from inside the block returns from the function and still closes the resource
fun early(): Int {
    val n = Res("e", false).use { r ->
        println("early " + r.name)
        if (r.name == "e") return 5
        6
    }
    return n
}

// the resource is closed before the finally of the enclosing try runs
fun ordered() {
    try {
        Res("f", false).use { println("in use") }
        println("after use")
    } finally {
        println("finally")
    }
}

fun main() {
    println("normal " + normal())
    bodyFails()
    bothFail()
    closeFails()
    println("early " + early())
    ordered()
}
