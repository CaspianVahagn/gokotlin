// kotlin.test assertSame / assertNotSame (P-438, EV-016): the same object is ===, a failure has the kotlin.test message
import kotlin.test.*

fun message(block: () -> Unit): String {
    try {
        block()
    } catch (e: AssertionError) {
        return e.message ?: "-"
    }
    return "passed"
}

class Box(val n: Int) {
    override fun toString(): String = "Box($n)"
}
// the identity of a value-like type (a String, a number) is a compile error, as `===` is (dialect.md): only classes and interfaces

fun main() {
    val a = Box(1)
    val b = Box(1)
    println(message { assertSame(a, a) })
    println(message { assertSame(a, b) })
    println(message { assertSame(a, b, "boxes") })
    println(message { assertNotSame(a, b) })
    println(message { assertNotSame(a, a) })
    println(message { assertNotSame(a, a, "same") })
    println(message { assertNotSame(a, b) })
}
