// Go reads every top-level function of a _test.go file that starts with Test, Benchmark, Example or Fuzz as a test of a fixed signature: such Kotlin names
// (the usual JUnit `testParse`, helpers `testData`, `exampleInput`) are unexported in Go, and only the generated TestX(t *testing.T) are tests
import kotlin.test.*

fun testData(): String = "abc"

fun exampleInput(): String = "x"

fun BenchmarkNumbers(): Int = 3

fun FuzzCorpus(): Int = 4

fun TestMain(): Int = 5

fun Tested(): Int = 6

class TestFixture(val text: String) {
    fun size(): Int = text.length
}

@Test
fun testParse() {
    assertEquals(3, parse(testData()))
}

@Test
fun testHelpersKeepTheirMeaning() {
    assertEquals(1, exampleInput().length)
    assertEquals(3, BenchmarkNumbers())
    assertEquals(4, FuzzCorpus())
    assertEquals(6, Tested())
    assertEquals(3, TestFixture(testData()).size())
}

class TestSuite {
    @Test
    fun testInAClass() {
        assertEquals(5, TestMain())
    }
}
