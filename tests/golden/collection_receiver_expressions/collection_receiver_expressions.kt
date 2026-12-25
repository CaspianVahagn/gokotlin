// P-497: the receiver of a collection function is a value of several branches: each branch of a `MutableList` gives the slice, of a set or a map the Go map
class Store(val names: MutableList<String>, var other: MutableList<String>?, val ids: Set<Int>, var ages: Map<String, Int>?) {
    var current: MutableList<String> = names
}

fun flag(b: Boolean) = b

fun elvis(s: Store): Int = (s.other ?: s.names).count { it == "a" }

fun branches(s: Store): List<String> = (when {
    flag(false) -> s.other!!
    s.other != null -> s.names
    else -> s.current
}).map { it + "!" }

fun tried(s: Store): List<String> = (try {
    s.names
} catch (e: IllegalStateException) {
    s.current
}).filter { it != "a" }

fun joined(s: Store): String = (try {
    s.names
} catch (e: IllegalStateException) {
    s.current
}).joinToString("-")

fun early(s: Store): Boolean = s.run {
    if (flag(true)) return@run names
    current
}.any { it == "b" }

fun safe(s: Store): String? = s.other?.firstOrNull { it == "a" }

fun set(s: Store): Int = (if (flag(true)) s.ids else emptySet()).fold(0) { a, x -> a + x }

fun map(s: Store): Int? = (s.ages ?: emptyMap()).values.maxOrNull()

fun main() {
    val s = Store(mutableListOf("a", "b"), null, setOf(1, 2), mapOf("a" to 3))
    println("${elvis(s)} ${branches(s)} ${tried(s)} ${joined(s)} ${early(s)} ${safe(s)} ${set(s)} ${map(s)}")
    s.other = mutableListOf("a", "a")
    s.ages = null
    println("${elvis(s)} ${branches(s)} ${safe(s)} ${map(s)}")
}
