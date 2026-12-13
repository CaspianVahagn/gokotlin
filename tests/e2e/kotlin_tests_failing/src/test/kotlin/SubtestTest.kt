package calc

import go.testing.T
import gokotlin.testing.*
import kotlin.test.*

// P-285: a failing and a panicking subtest are reported by name, and the test binary goes on with the next subtest (a plain t.run would end it)
@Test
fun failingSubtests(t: T) {
    t.subtest("passes") { assertEquals(5, add(2, 3)) }
    t.subtest("fails") { assertEquals(6, add(2, 3), "sum in a subtest") }
    t.subtest("panics") { error("boom in a subtest") }
    t.subtest("afterwards") { assertEquals(7, add(3, 4)) }
}
