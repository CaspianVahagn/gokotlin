// P-298: the stack of an exception and the trace of a Go panic name the real .kt file
fun pick(n: Int): Int {
    if (n == 0) throw IllegalStateException("zero")
    return 10 / n
}

fun divide(z: Int): Int = 10 / z

fun main(args: Array<String>) {
    when (args.firstOrNull()) {
        "stack" -> try {
            pick(0)
        } catch (e: IllegalStateException) {
            println(e.stackTraceToString())
        }
        "exception" -> pick(0)
        "panic" -> println(divide(0))
        else -> println("usage: line_paths stack|exception|panic")
    }
}
