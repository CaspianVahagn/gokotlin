// P-805: Kotlin's experimental syntax is off in gokt. The message says what to write instead and names no argument of kotlinc.
class A { companion { fun make() = 1 } }
class C(val xs: List<Int>) { companion object { operator fun of(vararg xs: Int) = C(xs.toList()) } }
class Log { fun add(s: String) = println(s) }
data class P(val x: Int, val y: Int)
error class NotFound

context(l: Log) fun work(n: Int) { l.add("w$n") }
fun find(): Int | NotFound = 1

fun main() {
    println(A.make())
    println([1, 2])
    for (i in [1, 2]) println(i)
    work(1, l = Log())
    val (a = x, b = y) = P(1, 2)
    for ((c = y) in listOf(P(1, 2))) println(c)
    listOf(P(1, 2)).forEach { (d = y) -> println(d) }
    typealias Names = List<String>
}
