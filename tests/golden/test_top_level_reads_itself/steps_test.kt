import kotlin.test.Test
import kotlin.test.assertEquals

val expected = three + down(1)
val up: (Int) -> Int = { if (it == 0) 0 else 2 + upAgain(it - 1) }

fun upAgain(n: Int): Int = up(n)

class StepsTest {
    @Test
    fun countsDown() {
        assertEquals(4, expected)
        assertEquals(6, up(3))
    }
}
