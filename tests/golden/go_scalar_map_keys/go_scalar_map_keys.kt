// P-540 (PH-011, ADR-0024): a defined Go integer, string or bool is the key of a Go map itself
import go.net.http.ConnState
import go.net.http.StateActive
import go.net.http.StateNew
import go.reflect.ChanDir
import go.time.April
import go.time.Duration
import go.time.March
import go.time.Millisecond
import go.time.Minute
import go.time.Month
import go.time.Second

data class Slot(val month: Month, val name: String)
value class Wait(val d: Duration)

fun <K> tally(xs: List<K>): Map<K, Int> {
    val out = mutableMapOf<K, Int>()
    for (x in xs) out[x] = (out[x] ?: 0) + 1
    return out
}

fun main() {
    val names = mutableMapOf<Month, String>()
    names[March] = "m"
    names[April] = "a"
    names[Month(3)] = "m2"
    println(names)
    println("${names[March]} ${names[Month(5)]} ${March in names} ${Month(5) in names}")
    println(names.getOrDefault(Month(7), "?"))
    for ((m, n) in mapOf(April to 1)) println("${m.toInt()} $n")
    names.remove(March)
    println(names.size)

    // one constant value is one key of a literal, the last value stays
    println(mapOf(March to "a", Month(3) to "b", April to "c"))
    println(setOf(March, April, March).size)
    println(setOf(Second, Millisecond * 1000, Second * 2).size)
    println(setOf(Second, Minute).size)
    val s = Second
    println(setOf(s, s * 2, s + s).size)
    // the last entry of a key wins, also a constant after a variable
    println(mapOf(s to "variable", Second to "constant", Minute to "m")[Second])
    println(mapOf(Second to "constant", s to "variable")[Second])

    println(listOf(March, April, March).groupBy { it }.mapValues { it.value.size }[March])
    println(listOf("a", "bb").associateBy { Month(it.length) }.keys.map { it.toInt() }.sorted())
    println(listOf(March, April, March).distinct().size)
    println(tally(listOf(StateNew, StateActive, StateNew))[StateNew])
    println(mapOf(Slot(March, "a") to 1)[Slot(Month(3), "a")])
    println(setOf(Wait(Second), Wait(Millisecond * 1000)).size)
    println(mapOf(March to 1) == mutableMapOf(Month(3) to 1))
    val states = mutableSetOf<ConnState>()
    states.add(StateNew)
    println("${StateNew in states} ${StateActive in states}")
    println(emptySet<ChanDir>().size)
}
