// P-820: a loop over the range of an own `operator fun rangeTo` looks like one over a range that is written there; the message says that the function cannot return it
class Day(val n: Int) {
    operator fun rangeTo(o: Day): IntRange = n..o.n
    operator fun rangeUntil(o: Day): IntRange = n until o.n
    val rest: IntRange get() = n..31
}

class Log(val name: String)

context(l: Log) operator fun Log.rangeTo(o: Day): LongRange = 1L..o.n.toLong()
fun letters(): CharRange = 'a'..'c'
fun down(n: Int): IntProgression = n downTo 1

fun main() {
    val a = Day(1)
    val b = Day(3)
    for (i in a..b) println(i)
    for (i in a..<b) println(i)
    with(Log("x")) { for (i in this..b) println(i) }
    for (c in letters()) println(c)
    for (i in down(3)) println(i)
    for (i in a.rest) println(i)
    for (i in (a..b) step 2) println(i)
    for (i in (a..b).reversed()) println(i)
    val r = a..b
    for (i in r) println(i)
}
