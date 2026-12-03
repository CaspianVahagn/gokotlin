package calc

import kotlin.test.*
import kotlinx.coroutines.*

// Kotlin tests next to the code under test (P-45): the same Go package, so `clamp` (internal) is visible; `gokt test` runs them with `go test`
class CalcTest {
    private val acc = Accumulator()

    @BeforeTest
    fun setUp() {
        acc.add(100)
    }

    @Test
    fun addsNumbers() {
        assertEquals(5, add(2, 3))
    }

    @Test
    fun aFreshAccumulatorPerTest() {
        assertEquals(100, acc.add(0).total())
    }

    @Test
    fun clampsInternally() {
        assertEquals(10, clamp(50, 0, 10))
        assertEquals(0, clamp(-5, 0, 10))
    }

    @Test
    fun failsWithTheRightException() {
        val e = assertFailsWith<IllegalStateException> { error("no") }
        assertEquals("no", e.message)
    }

    @Test
    fun squaresInParallel() = runBlocking {
        assertEquals(listOf(1, 4, 9, 16), squares(4))
    }
}

@Test
fun testNamedLikeJUnit() {
    assertTrue(add(1, 1) == 2)
}
