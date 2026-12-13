package q

/** Production code of package q: a clock the program reads and a helper that is internal to the package. */
interface Clock {
    fun now(): Long
}

class SystemClock : Clock {
    override fun now(): Long = 1_700_000_000L
}

internal fun stamp(clock: Clock, label: String): String = "$label@${clock.now()}"

fun describe(clock: Clock, label: String): String = stamp(clock, label)
