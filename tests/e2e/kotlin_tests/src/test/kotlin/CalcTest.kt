package calc

import go.testing.T
import gokotlin.httptest.*
import gokotlin.testing.*
import kotlin.test.*
import kotlinx.coroutines.*

// Kotlin tests next to the code under test (P-45): the same Go package, so `clamp` (internal) is visible; `gokt test` runs them with `go test`
class CalcTest {
    private val acc = Accumulator()

    @BeforeTest
    fun setUp() {
        acc.add(100)
    }

    @Test
    fun addsNumbers() {
        assertEquals(5, add(2, 3))
    }

    @Test
    fun aFreshAccumulatorPerTest() {
        assertEquals(100, acc.add(0).total())
    }

    @Test
    fun clampsInternally() {
        assertEquals(10, clamp(50, 0, 10))
        assertEquals(0, clamp(-5, 0, 10))
    }

    @Test
    fun failsWithTheRightException() {
        val e = assertFailsWith<IllegalStateException> { error("no") }
        assertEquals("no", e.message)
    }

    @Test
    fun squaresInParallel() = runBlocking {
        assertEquals(listOf(1, 4, 9, 16), squares(4))
    }
}

// a test that declares `t: T` gets Go's `*testing.T` (P-284): temp directories, cleanups, helpers and logs of `go test`
@Test
fun usesTheGoTest(t: T) {
    val dir = t.tempDir()
    assertDirectory(t, dir)
    var cleaned = false
    t.run("cleanup") { st -> st.cleanup { cleaned = true } }
    assertTrue(cleaned, "a subtest's cleanup ran when the subtest ended")
    t.log("sum is", add(2, 3))
}

// `t.helper()`: a failure in here is reported at the caller's line
fun assertDirectory(t: T, path: String) {
    t.helper()
    assertTrue(go.os.stat(path).isDir(), "$path is a directory")
}

@Test
fun testNamedLikeJUnit() {
    assertTrue(add(1, 1) == 2)
}

class AddCase(val name: String, val a: Int, val b: Int, val want: Int)

// P-285: a table test is a plain `for` over a list of a data-like class, one subtest per row (`go test -run TestTable/negative`); `t.subtest` makes a failing row fail only itself
@Test
fun table(t: T) {
    for (case in listOf(AddCase("small", 1, 2, 3), AddCase("negative", -5, 2, -3), AddCase("zero", 0, 0, 0))) {
        val ok = t.subtest(case.name) { st ->
            st.parallel()
            assertEquals(case.want, add(case.a, case.b))
        }
        assertTrue(ok, "subtest ${case.name} passed")
    }
}

@Test
fun nestedSubtests(t: T) {
    var ran = 0
    t.subtest("outer") { st ->
        st.subtest("inner") { ran++ }
        ran++
    }
    assertEquals(2, ran)
}

// P-285: `t.testServer(handler)` starts an httptest server that `t.Cleanup` closes when the test (and its subtests) ended
@Test
fun testServerLivesWithTheTest(t: T) {
    val mux = go.net.http.newServeMux()
    mux.handleFunc("/hi") { w, _ -> go.io.writeString(w, "hello") }
    val srv = t.testServer(mux)
    val url = srv.url
    assertEquals("hello", go.net.http.get(url + "/hi").bodyText())
    t.subtest("again") { st -> assertEquals("hello", go.net.http.get(url + "/hi").bodyText()) }
}
