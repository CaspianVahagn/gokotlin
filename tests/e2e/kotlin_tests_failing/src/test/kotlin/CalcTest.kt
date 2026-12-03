package calc

import kotlin.test.*

// a failing assertion must be reported at its .kt line: the e2e runner expects `go test` to fail and the output to name CalcTest.kt and the line of the assertion
class CalcTest {
    @Test
    fun passes() {
        assertEquals(5, add(2, 3))
    }

    @Test
    fun fails() {
        val total = Accumulator().add(2).add(3).total()
        assertEquals(6, total, "total of the accumulator")
    }
}
