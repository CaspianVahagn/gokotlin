// P-540 (ADR-0024): a Go type whose comparison is not Kotlin's `equals`, or that Go does not compare, is no key
import go.io.Seeker
import go.net.IP
import go.time.Month
import go.time.Time

fun main() {
    println(mutableMapOf<Time, Int>().size)
    println(setOf<IP>().size)
    println(setOf<Seeker>().size)
    println(mutableMapOf<Month?, Int>().size)
}
