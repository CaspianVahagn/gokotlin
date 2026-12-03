// a failing assertion: `go test` must fail and name the .kt line of the assertion (the `//line` directives reach `runtime.Caller` of `go test`)
import kotlin.test.*

@Test
fun passes() {
    assertEquals(42, double(21))
}

@Test
fun failsOnTheLineOfTheAssertion() {
    println("before")
    assertEquals(7, double(3), "doubling")
    println("not reached")
}

@Test
fun failsWithAnUncaughtException() {
    error("boom")
}

@Test
fun afterTheFailuresTheNextTestStillRuns() {
    assertNotNull("x")
}
