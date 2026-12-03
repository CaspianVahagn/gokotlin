// one instance of the test class per test (decision 4): the state of a test is never seen by another, whatever the order, and a hook runs on the same instance as its test
import kotlin.test.*

class TallyTest {
    private val tally = Tally()
    private var calls = 0
    private var prepared = false

    @BeforeTest
    fun prepare() {
        prepared = true
    }

    @Test
    fun first() {
        calls++
        tally.add(1)
        assertEquals(1, calls)
        assertEquals(1, tally.total)
        assertTrue(prepared)
    }

    @Test
    fun second() {
        calls++
        tally.add(10)
        assertEquals(1, calls)
        assertEquals(10, tally.total)
    }

    @Test
    fun third() {
        assertEquals(0, calls)
        assertEquals(0, tally.total)
    }
}

object SharedStateTest {
    var runs = 0

    @Test
    fun anObjectIsUsedAsItIs() {
        runs++
        assertTrue(runs >= 1)
    }
}
