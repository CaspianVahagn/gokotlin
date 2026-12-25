// P-581: an anonymous object as a default argument: generic open classes, recursion, two objects, captured lambdas and lists
interface P<T> { fun next(): T }
open class Gop<T>(val v: T) {
    protected val pr = 5
    open fun nm(): String = "gop"
    fun f(p: P<String> = object : P<String> { override fun next(): String = nm() + v + pr }): String = p.next()
    fun g(p: P<T> = object : P<T> { override fun next(): T = v }): T = p.next()
    fun ls2(n: Int): List<P<String>> = List(n) { i -> object : P<String> { override fun next(): String = nm() + i } }
}
class Sg : Gop<Int>(3) { override fun nm() = "sg" }
fun outer(k: Int): Int { val m = k + 1
    val f = fun(x: Int): P<Int> = run { object : P<Int> { override fun next(): Int = x + m } }
    return f(3).next() }
fun rec(n: Int, p: P<Int> = object : P<Int> { override fun next(): Int = if (n == 0) 0 else n + rec(n - 1) }): Int = p.next()
fun two(a: Int, p: P<Int> = object : P<Int> { override fun next(): Int = a }, q: P<Int> = object : P<Int> { override fun next(): Int = p.next() + a }): Int = q.next()
suspend fun sus(x: Int, p: P<Int> = object : P<Int> { override fun next(): Int = x }): Int = p.next()
sealed class Se(val n: Int) { class A(n: Int, val p: P<Int> = object : P<Int> { override fun next(): Int = n + 1 }) : Se(n)
}
fun <T : Comparable<T>> cmp(a: T, b: T, p: P<T> = object : P<T> { override fun next(): T = if (a > b) a else b }): T = p.next()
fun mut(xs: MutableList<Int>, p: P<Int> = object : P<Int> { override fun next(): Int { xs.add(9)
    return xs.size } }): Int = p.next() + p.next()
fun late(f: (Int) -> Int = { it + 1 }, p: P<Int> = object : P<Int> { override fun next(): Int = f(4) }): Int = p.next()
fun dflt(c: Comparator<Int> = object : Comparator<Int> { override fun compare(a: Int, b: Int): Int = b - a }): List<Int> = listOf(1, 3, 2).sortedWith(c)
fun main() {
    println(Sg().f()); println(Gop("x").f()); println(Sg().g()); println(Gop("x").g()); println(Sg().ls2(2).map { it.next() })
    println(outer(2)); println(rec(4)); println(two(5)); println(Se.A(4).p.next()); println(cmp(3, 7)); println(cmp("b", "a")); val l = mutableListOf(1); println(mut(l)); println(l)
    println(late()); println(late({ it * 2 })); println(dflt())
}
