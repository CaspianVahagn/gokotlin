// P-580: anonymous objects as inferred type arguments in a library, also in an inline function of it
package lib

interface P<T> { fun next(): T }
fun ints(n: Int): List<P<Int>> = List(n) { i -> object : P<Int> { override fun next(): Int = i * n } }
fun <T> gen(xs: List<T>): List<P<T>> = xs.map { object : P<T> { override fun next(): T = it } }
fun own(n: Int): Int = List(n) { i -> object { val sq = i * i } }.sumOf { it.sq }
inline fun <T> each(xs: List<T>, crossinline f: (T) -> Int): List<P<Int>> = xs.map { object : P<Int> { override fun next(): Int = f(it) } }
inline fun <reified T> isA(xs: List<Any>): List<P<Boolean>> = xs.map { object : P<Boolean> { override fun next(): Boolean = it is T } }
