package q

/**
 * Test fixtures (P-296): written once, used by the tests of q and of r. They are ordinary Go files of package q that only `gokt test` writes;
 * `gokt build` leaves them out, so the program has no trace of them.
 */
const val TEST_LABEL = "fixture"

/** A fake clock that the tests move by hand. */
class FakeClock(var time: Long = 42L) : Clock {
    override fun now(): Long = time
    fun advance(by: Long) { time += by }
}

/** Its keys keep their order as JSON. */
fun orderedLabels(): LinkedHashMap<String, Int> = linkedMapOf("z" to 1, TEST_LABEL to 2)

/** A builder function; it uses an `internal` declaration of the production code of its package. */
fun fixtureStamp(clock: Clock = FakeClock()): String = stamp(clock, TEST_LABEL)
