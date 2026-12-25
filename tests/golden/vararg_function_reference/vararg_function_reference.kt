// P-509: a reference to a function with a `vararg` is a function of the array, and more shapes of a `fun interface` with one.
fun sum(vararg xs: Int): Int = xs.sum()
fun cnt(vararg xs: String): Int = xs.size
class K { fun m(k: Int, vararg xs: String): Int = k + xs.size }
fun first() {
    val f: (IntArray) -> Int = ::sum
    println(f(intArrayOf(1, 2)))
    val g: (Array<out String>) -> Int = ::cnt
    println(g(arrayOf("a")))
    val h = K()::m
    println(h(3, arrayOf("a")))
    val q: (String, String) -> Int = ::cnt
    println(q("a", "b"))
    val z: () -> Int = ::sum
    println(z())
}
class T0 { fun two(vararg xs: Int): List<Int> = xs.toList() }
fun interface F { fun f(vararg xs: Int?): Int }
fun interface D { fun d(vararg xs: Double, tag: String): String }
fun interface L { fun l(vararg ls: () -> Int): Int }
fun interface NN<T> { fun f(vararg xs: T): T? }
fun interface Q { fun q(f: String, vararg xs: Any?): String }
data class Pt(val x: Int)
fun gen2(r: (IntArray) -> List<Int>) = r(intArrayOf(9, 8))
fun <T> pick(vararg xs: T): T = xs[0]
fun vint(vararg xs: Int): Int { xs[0] = 5; return xs.size }
fun optional(tag: String?, vararg xs: Int): Int? = if (tag == null) null else xs.size
fun main() {
    first()
    println(gen2(T0()::two))
    val un: (T0, IntArray) -> List<Int> = T0::two; println(un(T0(), intArrayOf(1)))
    println(F { it.count { x -> x == null } }.f(1, null, null))
    println(D { xs, tag -> tag + xs.size }.d(1.0, 2.0, tag = "t"))
    println(L { it[0]() + it.size }.l({ 4 }, { 5 }))
    println(NN<Int> { if (it.size == 0) null else it[0] }.f(3)); println(NN<Int> { if (it.size == 0) null else it[0] }.f())
    println(NN<Pt> { it[0] }.f(Pt(3))); println(NN<Pt> { null }.f())
    println(Q { f, xs -> f + xs.size + xs[0] }.q("f", 1, "b", null))
    val a = intArrayOf(1, 2); val r: (IntArray) -> Int = ::vint; println(r(a)); println(a[0])
    val g: (Array<out Pt>) -> Pt = ::pick; println(g(arrayOf(Pt(1))))
    val o: (String?, IntArray) -> Int? = ::optional; println(o(null, a)); println(o("a", a))
    val rs = listOf<(IntArray) -> Int>(::vint, ::vint); println(rs[1](intArrayOf(3, 3, 3)))
    val f1: (Int, Int) -> Int = ::vint; println(f1(1, 2))
}
