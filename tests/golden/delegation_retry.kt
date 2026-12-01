// a lazy whose initialiser throws: the exception reaches the reader, and the next read runs the initialiser again (Q121)
class Holder {
    var attempts = 0

    val v: Int by lazy {
        attempts++
        println("init " + attempts)
        if (attempts == 1) throw IllegalStateException("first try fails")
        42
    }
}

fun main() {
    val h = Holder()
    try {
        println(h.v)
    } catch (e: IllegalStateException) {
        println("caught " + e.message)
    }
    println(h.v)
    println(h.v)
    println("attempts " + h.attempts)
}
