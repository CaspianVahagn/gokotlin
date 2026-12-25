// P-550: anonymous objects of generic declarations of a library package, one of them in an inline function that a program inlines
package lib

interface P<T> { fun next(): T }

fun <T> of(xs: List<T>): P<T> = object : P<T> { override fun next(): T = xs.last() }

fun <T> maybe(x: T?): P<T?> = object : P<T?> { override fun next(): T? = x }

class Box<A>(val a: A) {
    fun <B> pair(b: B): P<Pair<A, B>> = object : P<Pair<A, B>> { override fun next() = Pair(a, b) }
}

inline fun <T, R> map(p: P<T>, crossinline f: (T) -> R): P<R> = object : P<R> { override fun next(): R = f(p.next()) }

fun <T> distinct(): P<(T) -> Boolean> = object : P<(T) -> Boolean> {
    val seen = mutableSetOf<T>()
    override fun next(): (T) -> Boolean = { seen.add(it) }
}
