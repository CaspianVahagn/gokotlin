package q

import kotlin.test.*

class QTest {
    @Test
    fun fixturesOfTheSamePackage() {
        val clock = FakeClock(7L)
        assertEquals("fixture@7", fixtureStamp(clock))
        clock.advance(3L)
        assertEquals("x@10", describe(clock, "x"))
    }
}
