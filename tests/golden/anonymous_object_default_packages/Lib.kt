// P-581: defaults of a library that are anonymous objects and read parameters or `this`; a call from another package takes them from a helper of the library (P-230)
package lib

interface P<T> { fun next(): T }
fun <T> run1(x: T, p: P<T> = object : P<T> { override fun next(): T = x }): T = p.next()
fun plain(x: Int, y: Int = x + 1, p: P<Int> = object : P<Int> { override fun next(): Int = x * 100 + y }): Int = p.next()
class Box<A>(val a: A, private val n: Int) {
    fun get(k: Int = 1, p: P<Pair<A, Int>> = object : P<Pair<A, Int>> { override fun next(): Pair<A, Int> = Pair(a, n + k) }): Pair<A, Int> = p.next()
}
class K<T>(x: T, val p: P<T> = object : P<T> { override fun next(): T = x })
open class Op(val v: Int) {
    private var cnt = 0
    open fun name(): String = "op"
    fun f(p: P<String> = object : P<String> { override fun next(): String { cnt += 1; return name() + v + cnt } }): String = p.next()
}
fun String.ext(p: P<Int> = object : P<Int> { override fun next(): Int = length }): Int = p.next()
fun lst(xs: List<Int>, ps: List<P<Int>> = xs.map { object : P<Int> { override fun next(): Int = it + xs.size } }): Int = ps.sumOf { it.next() }
fun opt(x: Int?, p: P<String> = object : P<String> { override fun next(): String = "o$x" }): String = p.next()
