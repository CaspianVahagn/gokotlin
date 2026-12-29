// P-820: the ways out of an own operator that would return a range: it returns a list, or the loop has the two bounds
class Day(val n: Int) {
    operator fun rangeTo(o: Day): List<Int> = (n..o.n).toList()
    operator fun rangeUntil(o: Day): List<Int> = (n until o.n).toList()
    val rest: List<Int> get() = (n..5).toList()
}

fun main() {
    val a = Day(1)
    val b = Day(4)
    for (i in a..b) println(i)
    for (i in a..<b) println(i)
    for (i in b..a) println("none $i")
    for (i in a.n..b.n) println(i)
    for ((i, n) in (a..b).withIndex()) println("$i: $n")
    val r = a..b
    for (i in r.reversed()) println(i)
    println(r)
    println(2 in a..b)
    println((a..b).map { it * 2 })
    for (i in b.rest) println(i)
}
