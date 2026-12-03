// a test that runs coroutines with runBlocking (no runTest: ADR-0029 has no virtual time), under `go test -race`
import kotlin.test.*
import kotlinx.coroutines.*

class WorkTest {
    @Test
    fun sumsInParallel() = runBlocking {
        assertEquals(12, sumAsync(listOf(1, 2, 3)))
    }

    @Test
    fun manyChildrenShareACounter() = runBlocking {
        val total = Chan<Int>(100)
        coroutineScope {
            for (i in 1..50) launch { total.send(i) }
        }
        var sum = 0
        for (i in 1..50) sum += total.receive()
        assertEquals(1275, sum)
    }

    @Test
    fun anAssertionInAChildFailsTheTest() = runBlocking {
        val e = assertFails {
            runBlocking {
                coroutineScope {
                    launch { assertEquals(1, 2, "in a child") }
                }
            }
        }
        assertTrue(e is AssertionError)
    }
}

@Test
fun topLevelWithRunBlocking() = runBlocking {
    val d = async { 6 * 7 }
    assertEquals(42, d.await())
}
