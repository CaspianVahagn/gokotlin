package r

import kotlin.test.*
import q.FakeClock
import q.TEST_LABEL
import q.fixtureStamp
import q.orderedLabels

// the names of main declarations and of a local of `q`: the tests give way (P-809)
private const val LIMIT = 1024 * 1024
private val label = "l"

class RTest {
    @Test
    fun fixturesOfAnotherPackage() {
        val clock = FakeClock()
        assertEquals("report: fixture@42", Reporter(clock).report(TEST_LABEL))
        assertEquals("fixture@42", fixtureStamp(clock))
        assertFalse(over(LIMIT))
        assertEquals("{\"z\":1,\"fixture\":2}", json(orderedLabels()))
        assertEquals("l", label)
    }
}
