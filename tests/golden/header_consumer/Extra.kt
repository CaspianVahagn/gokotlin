package lib.extra

import lib.Point

// a second package of the library: a data class that the program keys a set with, and a use of the first package
data class Tag(val name: String)

fun origin() = Point(0, 0)

@Suppress("NOTHING_TO_INLINE")
inline fun <T> firstOr(xs: List<T>, fallback: T): T = if (xs.isEmpty()) fallback else xs[0]
