// P-582, P-583: casts to a type parameter with a nullable type argument and comparisons with a narrowed `T?` in a library package
package lib

interface Source<T> { fun next(): T }

class Slot<T>(private val x: Any?) : Source<T?> {
    override fun next(): T? = x as T?
    fun safe(): T? = x as? T
}

fun <T> cast(x: Any?): T = x as T

fun <T> source(x: Any?): Source<T?> = object : Source<T?> { override fun next(): T? = x as T? }

inline fun <reified T> isOf(x: Any?): Boolean = x is T?

fun <T : Comparable<T>> largest(xs: List<T>): T? {
    var m: T? = null
    for (x in xs) if (m == null || x > m) m = x
    return m
}
