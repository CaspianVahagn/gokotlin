// P-367: a SCREAMING_CASE name is lower camel case when it is unexported, and keeps its spelling when it is exported
private const val MAX_CHILD_RUNE_SCAN = 4
internal const val LIMIT_STEP = 2
const val PUBLIC_LIMIT = 10
private val RETRY_COUNT_2 = 3
private const val LIMIT_STEP_ALT = 5

// a clash: the private `maxChildRuneScan` and the private `MAX_CHILD_RUNE_SCAN` are one name
private const val maxChildRuneScan = 9

class Scanner {
    private val BUFFER_SIZE = 64
    fun size(): Int = BUFFER_SIZE + MAX_CHILD_RUNE_SCAN
}

fun scan(): Int = MAX_CHILD_RUNE_SCAN + LIMIT_STEP + PUBLIC_LIMIT + RETRY_COUNT_2 + LIMIT_STEP_ALT + maxChildRuneScan

fun main() {
    println(scan())
    println(Scanner().size())
}
