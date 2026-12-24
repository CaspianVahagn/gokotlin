// P-481 (Q1220): a `for` loop whose variable is declared with a wider type than the elements (`for (x: Int? in ints)`), and the loops of an inlined function with a wider `T`.
inline fun <T> coll(it: Iterable<T>): List<T> { val r = mutableListOf<T>(); for (x in it) r.add(x); return r }
inline fun <T> coll2(a: Iterable<T>, b: Iterable<T>): List<T> { val r = mutableListOf<T>(); for (x in a) r.add(x); for (x in b) r.add(x); return r }
fun it(xs: Iterable<Int>) { for (x: Int? in xs) println(x) }
fun main() {
    val a = listOf(1, 2)
    val out = mutableListOf<Int?>()
    for (x: Int? in a) out.add(x)
    val o2 = mutableListOf<Any>()
    for (x: Any in a) o2.add(x)
    for ((i, x) in a.withIndex()) o2.add(i + x)
    println(out); println(o2); it(a); more(); even(); println(coll<Int?>(a)); println(coll2(a, listOf<Int?>(3)))
}
data class Sg(val a: Int)
@JvmInline value class Vx(val n: Int)
open class An { open fun s() = "an" }
class Do : An() { override fun s() = "do"; fun bark() = "wau" }
fun <T : Any> nul(xs: List<T>): String { var r = ""; for (x: T? in xs) { if (x != null) r += x.toString() + opt(x) }; return r }
fun <T : Any> opt(x: T?): Boolean = x == null
fun more() {
    val a = listOf(1, 2); val fs = mutableListOf<() -> Int?>()
    for (x: Int? in a) { if (x == null) continue; fs.add { x } }
    println(fs.map { it() })
    for ((k: Any, v: Int?) in mapOf("a" to 1)) { println(k is String); println(v?.plus(1)) }
    for ((i: Int?, x: Int?) in a.withIndex()) println("$i $x")
    for (x: Int? in setOf(1)) println(x ?: 0); for (x: Double? in sequenceOf(1.5)) println(x ?: 0.0); for (x: Any? in mapOf(1 to 2).values) println(x as? Int)
    for (c: Char? in "ab") println(c?.code); for (x: Int? in arrayOf(1)) println(x == null); for (x: Int? in intArrayOf(1)) println(x == null)
    for (x: An in listOf(Do())) { println(if (x is Do) x.bark() else x.s()); var y = x; y = An(); println(y.s()) }
    for (x: Vx? in listOf(Vx(1))) println(x?.n); for (x: Sg? in listOf(Sg(1))) println(x?.a)
    println(nul(a)); println(nul(listOf("x"))); println(nul(listOf(Sg(1))))
}
enum class Cc { R }
value class Mv(val a: Int, val b: Int)
fun even() { for (x: Cc? in listOf(Cc.R)) println(x?.name); for (x: Mv? in listOf(Mv(1, 2))) println(x?.b); for (x: Any in listOf(Mv(1, 2))) println(x is Mv) }
