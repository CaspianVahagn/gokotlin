// P-805: the ways out that the messages of missing_features_unsupported name.
class A { companion object { fun make() = 1 } }
class C(val xs: List<Int>) { companion object { fun of(vararg xs: Int) = C(xs.toList()) } }
class Log { fun add(s: String) = println(s) }
data class P(val x: Int, val y: Int)
typealias Names = List<String>
class Table { typealias Row = List<Int>; fun row(): Row = listOf(4, 5) }

sealed interface Found
class Value(val n: Int) : Found
object NotFound : Found

context(l: Log) fun work(n: Int) { l.add("w$n") }
fun find(n: Int): Found = if (n > 0) Value(n) else NotFound
fun show(f: Found) = when (f) { is Value -> "value ${f.n}"; NotFound -> "not found" }

fun main() {
    println(A.make())
    println(C.of(1, 2).xs)
    for (i in listOf(1, 2)) println(i)
    println(setOf(3).size + arrayOf(1, 2).size + mutableListOf(1, 2).size)
    context(Log()) { work(1) }
    (val a = x, val b = y) = P(1, 2)
    println("$a $b")
    (val first, val s = second) = 7 to "seven"
    println("$first $s")
    for ((val c = y) in listOf(P(1, 2))) println(c)
    listOf(P(1, 3)).forEach { (val d = y) -> println(d) }
    val names: Names = listOf("n")
    println("$names ${Table().row()}")
    println(show(find(1)) + ", " + show(find(0)))
}
