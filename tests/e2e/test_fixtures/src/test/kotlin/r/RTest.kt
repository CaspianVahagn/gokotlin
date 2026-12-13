package r

import kotlin.test.*
import q.FakeClock
import q.TEST_LABEL
import q.fixtureStamp

class RTest {
    @Test
    fun fixturesOfAnotherPackage() {
        val clock = FakeClock()
        assertEquals("report: fixture@42", Reporter(clock).report(TEST_LABEL))
        assertEquals("fixture@42", fixtureStamp(clock))
    }
}
