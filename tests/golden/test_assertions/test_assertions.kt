// the kotlin.test assertions used outside of a test (P-45, ADR-0031): a failed one throws an AssertionError, which is an Error and not an Exception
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
    override fun equals(other: Any?): Boolean = other is Box && other.n == n
    override fun hashCode(): Int = n
    override fun toString(): String = "Box($n)"
}

fun main() {
    println(message { assertEquals(1, 1) })
    println(message { assertEquals(1, 2) })
    println(message { assertEquals("a", "b", "strings") })
    println(message { assertEquals(Box(1), Box(2)) })
    println(message { assertEquals(1.0, 1.05, 0.1) })
    println(message { assertEquals(1.0, 1.5, 0.1) })
    println(message { assertNotEquals(3, 3) })
    println(message { assertNotEquals(3, 4) })
    println(message { assertTrue(false) })
    println(message { assertTrue(1 > 2, "ordering") })
    println(message { assertFalse(true) })
    println(message { assertNull("x") })
    println(message { assertNull(null) })
    val s: String? = "text"
    println(assertNotNull(s).length)
    val none: String? = if (s == "text") null else "x"
    println(message { assertNotNull(none) })
    println(message { fail("always") })
    println(message { fail() })
    println(message { assertContentEquals(listOf(1, 2), listOf(1, 2)) })
    println(message { assertContentEquals(listOf(1, 2), listOf(1, 3)) })
    println(message { assertContentEquals(intArrayOf(1, 2), intArrayOf(1, 2)) })
    println(message { assertContentEquals(arrayOf("a"), arrayOf("b")) })

    val e = assertFailsWith<IllegalStateException> { throw IllegalStateException("boom") }
    println(e.message)
    println(assertFailsWith<RuntimeException> { throw IllegalArgumentException("sub") }.message)
    println(message { assertFailsWith<IllegalStateException> { println("nothing thrown") } })
    println(message { assertFailsWith<IllegalStateException>("typed") { throw IllegalArgumentException("other") } })
    println(assertFails { error("failed") }.message)
    println(message { assertFails { } })
    // an AssertionError is an Error: catch (e: Exception) does not swallow it
    try {
        try {
            assertEquals(1, 2)
        } catch (e: Exception) {
            println("swallowed")
        }
    } catch (e: Error) {
        println("error: " + e)
    }
}
