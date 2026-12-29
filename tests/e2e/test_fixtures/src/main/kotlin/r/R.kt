package r

import go.encoding.json.marshal
import q.Clock
import q.describe

/** Package r depends on q: its tests need the same fake clock as the tests of q. */
class Reporter(private val clock: Clock) {
    fun report(what: String): String = "report: " + describe(clock, what)
}

/** The program has no ordered map: only a fixture has one, and the import that makes it JSON is in the fixture's file (P-809). */
fun json(x: Any): String = marshal(x).decodeToString()

private const val LIMIT = 1024 * 1024

fun over(n: Int): Boolean = n > LIMIT
