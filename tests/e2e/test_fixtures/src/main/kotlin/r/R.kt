package r

import q.Clock
import q.describe

/** Package r depends on q: its tests need the same fake clock as the tests of q. */
class Reporter(private val clock: Clock) {
    fun report(what: String): String = "report: " + describe(clock, what)
}
