// the code under test: a test file of the same package may use it, internal names too
fun add(a: Int, b: Int): Int = a + b

internal fun secret(): String = "hidden"

class Counter {
    var n = 0
    fun inc(): Int {
        n++
        return n
    }
}

fun main() {
    println(add(1, 2))
}
