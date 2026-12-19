package shop

import kotlin.test.*

class ShopTest {
    @Test
    fun theLibraryOfTwoPackagesRuns() {
        assertEquals("HELLO, BOB", welcome("bob"))
    }
}
