package store

import kotlin.test.*
import shop.dsl.fixtureCart

class StoreTest {
    @Test
    fun theLibrarysDslBuildsTheCart() {
        val c = starter("bob")
        assertEquals("bob", c.owner)
        assertEquals(listOf("book", "gadget", "gift"), kinds(c))
    }

    @Test
    fun defaultArgumentsReachTheLibrarysCode() {
        val c = starter("bob")
        assertEquals("gadget:lamp", c.items[1].name)
    }

    @Test
    fun theLibrarysInlineFunctionRunsInThisPackage() {
        assertEquals(10, price(starter("bob")))
    }

    @Test
    fun aFixtureOfThePathDependencyIsCompiledWithTheTests() {
        assertEquals(listOf("gift"), kinds(fixtureCart("ann")))
    }
}
