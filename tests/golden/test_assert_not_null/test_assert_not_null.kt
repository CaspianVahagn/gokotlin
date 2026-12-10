// GK-013: assertNotNull and assertTrue / assertFalse carry a contract, so the value is smart-cast after the call without !!
import kotlin.test.*

class User(val name: String)

fun find(id: Int): User? = if (id > 0) User("user$id") else null

fun main() {
    val u = find(1)
    assertNotNull(u)
    println(u.name)
    val v: String? = "text"
    assertNotNull(v, "message")
    println(v.length)
    val flag: Boolean = u.name.isNotEmpty()
    assertTrue(flag)
    assertFalse(!flag)
    println(assertNotNull(find(2)).name)
    val missing = find(0)
    try {
        assertNotNull(missing)
    } catch (e: AssertionError) {
        println(e.message)
    }
}
