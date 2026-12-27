// P-778: a `var` that Kotlin reads as the narrower type of the value it was given last, where the Go types differ
interface Shape { fun area(): Int }
data class Sq(val s: Int) : Shape { override fun area(): Int = s * s }

fun take(p: Pair<String, Int>): Int = p.second
fun takeWide(p: Pair<String, Int?>): Int? = p.second
fun sides(xs: List<Sq>): Int = xs.sumOf { it.s }

fun iterable(v: List<Int>): Int { var q: Iterable<Int> = v; q = v; return q.count() }
fun mutable(v: MutableList<Int>): Int { var q: Iterable<Int> = v; q = v; v.add(9); return q.count() + q.first() }

fun pair(v: Pair<String, Int>): Int? { var q: Pair<String, Int?> = v; q = v; return q.second }
fun block(v: Pair<String, Int>): Int { var q: Pair<String, Int?> = v; q = run { val k = v; k }; return (q.second ?: 0) + 1 }
fun whole(v: Pair<String, Int>) {
    var q: Pair<String, Int?> = "" to null
    println(q.second)
    q = v
    val (name, n) = q
    println("$name ${n + 1} ${take(q)} ${takeWide(q)} $q ${q == v}")
}
fun nullable(v: Pair<String, Int>?): String {
    var q: Pair<String, Int?>? = null
    q = v
    return "${q?.second} ${q == null}"
}
fun nested(v: Pair<Pair<Sq, Int>, Int>) {
    var q: Pair<Pair<Shape, Any>, Int?> = v
    q = v
    println("${q.first.first.s} ${q.first.second + 1} ${q.second + 1}")
}
fun triple(v: Triple<Int, Sq, String>) { var q: Triple<Int?, Shape, Any> = v; q = v; println("${q.first + 1} ${q.second.s} ${q.third.length}") }
fun entry(v: Map.Entry<String, Int>) {
    var q: Map.Entry<String, Int?>? = null
    q = v
    println("${q.key} ${q.value + 1}")
}
fun loop(vs: List<Pair<String, Int>>): Int {
    var best: Pair<String, Int?> = "" to null
    var sum = 0
    for (v in vs) { best = v; sum += best.second }
    return sum + (best.second ?: 0)
}
fun list(v: List<Sq>): Int {
    var q: List<Shape> = emptyList()
    println(q.size)
    q = v
    var n = 0
    for (x in q) n += x.s
    return n + q.size + q[0].s + q.sumOf { it.s } + sides(q)
}
fun function(v: (Int) -> Int): Int { var q: (Int) -> Int? = { null }; println(q(1)); q = v; return (q(2) ?: 0) + q(1) }

fun main() {
    println("${iterable(listOf(1, 2))} ${mutable(mutableListOf(1, 2))}")
    println("${pair("a" to 1)} ${block("a" to 1)}")
    whole("b" to 2)
    println("${nullable("c" to 3)} ${nullable(null)}")
    nested((Sq(2) to 3) to 4)
    triple(Triple(1, Sq(2), "xyz"))
    entry(mapOf("k" to 5).entries.first())
    println("${loop(listOf("a" to 1, "b" to 2))} ${list(listOf(Sq(1), Sq(2)))}")
    println(function { it * 10 })
}
