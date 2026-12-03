// kotlin.test (P-45, ADR-0031): a top-level @Test function and a test class, one instance per test
import kotlin.test.*

@Test
fun additionWorks() {
    assertEquals(3, add(1, 2))
    assertTrue(add(2, 2) == 4)
}

@Test
fun internalNamesOfThePackageAreVisible() {
    assertEquals("hidden", secret())
}

class CounterTest {
    private val counter = Counter()

    @Test
    fun startsAtZero() {
        assertEquals(0, counter.n)
        counter.inc()
    }

    @Test
    fun alsoStartsAtZero() {
        assertEquals(0, counter.n)
    }

    @Test
    fun `counts up`() {
        counter.inc()
        assertEquals(2, counter.inc())
    }

    @Test
    fun failsOnAnException() {
        assertFailsWith<IllegalStateException> { error("expected") }
    }
}
