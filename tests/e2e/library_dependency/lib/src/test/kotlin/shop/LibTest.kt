package shop

import kotlin.test.*

// the tests of a library are not compiled by the project that depends on it (ADR-0045 #2): this file would not even compile in the application's package set
class LibTest {
    @Test
    fun neverRunByTheApplication() {
        assertEquals(1, 2)
    }
}
