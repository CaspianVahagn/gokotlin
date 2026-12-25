package kotlin.collections

import kotlin.sequences.Sequence
import kotlin.sequences.toList

// P-502: the largest and smallest element (or value) by a Comparator. The first of equal ones is kept, as in Kotlin; an empty collection has none.

/** The largest element by [comparator]; fails on an empty list. */
public inline fun <T> List<T>.maxWith(comparator: Comparator<in T>): T {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = this[0]
    for (i in 1 until size) {
        if (comparator.compare(best, this[i]) < 0) {
            best = this[i]
        }
    }
    return best
}

/** The smallest element by [comparator]; fails on an empty list. */
public inline fun <T> List<T>.minWith(comparator: Comparator<in T>): T {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = this[0]
    for (i in 1 until size) {
        if (comparator.compare(best, this[i]) > 0) {
            best = this[i]
        }
    }
    return best
}

public inline fun <T> List<T>.maxWithOrNull(comparator: Comparator<in T>): T? {
    if (isEmpty()) {
        return null
    }
    var best = this[0]
    for (i in 1 until size) {
        if (comparator.compare(best, this[i]) < 0) {
            best = this[i]
        }
    }
    return best
}

public inline fun <T> List<T>.minWithOrNull(comparator: Comparator<in T>): T? {
    if (isEmpty()) {
        return null
    }
    var best = this[0]
    for (i in 1 until size) {
        if (comparator.compare(best, this[i]) > 0) {
            best = this[i]
        }
    }
    return best
}

/** The largest value of [selector] by [comparator]; fails on an empty list. */
public inline fun <T, R> List<T>.maxOfWith(comparator: Comparator<in R>, selector: (T) -> R): R {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = selector(this[0])
    for (i in 1 until size) {
        val value = selector(this[i])
        if (comparator.compare(best, value) < 0) {
            best = value
        }
    }
    return best
}

/** The smallest value of [selector] by [comparator]; fails on an empty list. */
public inline fun <T, R> List<T>.minOfWith(comparator: Comparator<in R>, selector: (T) -> R): R {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = selector(this[0])
    for (i in 1 until size) {
        val value = selector(this[i])
        if (comparator.compare(best, value) > 0) {
            best = value
        }
    }
    return best
}

public inline fun <T, R> List<T>.maxOfWithOrNull(comparator: Comparator<in R>, selector: (T) -> R): R? {
    if (isEmpty()) {
        return null
    }
    var best = selector(this[0])
    for (i in 1 until size) {
        val value = selector(this[i])
        if (comparator.compare(best, value) < 0) {
            best = value
        }
    }
    return best
}

public inline fun <T, R> List<T>.minOfWithOrNull(comparator: Comparator<in R>, selector: (T) -> R): R? {
    if (isEmpty()) {
        return null
    }
    var best = selector(this[0])
    for (i in 1 until size) {
        val value = selector(this[i])
        if (comparator.compare(best, value) > 0) {
            best = value
        }
    }
    return best
}

public inline fun <T> Set<T>.maxWith(comparator: Comparator<in T>): T = toList().maxWith(comparator)

public inline fun <T> Set<T>.minWith(comparator: Comparator<in T>): T = toList().minWith(comparator)

public inline fun <T> Set<T>.maxWithOrNull(comparator: Comparator<in T>): T? = toList().maxWithOrNull(comparator)

public inline fun <T> Set<T>.minWithOrNull(comparator: Comparator<in T>): T? = toList().minWithOrNull(comparator)

public inline fun <T, R> Set<T>.maxOfWith(comparator: Comparator<in R>, selector: (T) -> R): R = toList().maxOfWith(comparator, selector)

public inline fun <T, R> Set<T>.minOfWith(comparator: Comparator<in R>, selector: (T) -> R): R = toList().minOfWith(comparator, selector)

public inline fun <T, R> Set<T>.maxOfWithOrNull(comparator: Comparator<in R>, selector: (T) -> R): R? = toList().maxOfWithOrNull(comparator, selector)

public inline fun <T, R> Set<T>.minOfWithOrNull(comparator: Comparator<in R>, selector: (T) -> R): R? = toList().minOfWithOrNull(comparator, selector)

public inline fun <T> Iterable<T>.maxWith(comparator: Comparator<in T>): T = toList().maxWith(comparator)

public inline fun <T> Iterable<T>.minWith(comparator: Comparator<in T>): T = toList().minWith(comparator)

public inline fun <T> Iterable<T>.maxWithOrNull(comparator: Comparator<in T>): T? = toList().maxWithOrNull(comparator)

public inline fun <T> Iterable<T>.minWithOrNull(comparator: Comparator<in T>): T? = toList().minWithOrNull(comparator)

public inline fun <T> Array<out T>.maxWith(comparator: Comparator<in T>): T = asList().maxWith(comparator)

public inline fun <T> Array<out T>.minWith(comparator: Comparator<in T>): T = asList().minWith(comparator)

public inline fun <T> Array<out T>.maxWithOrNull(comparator: Comparator<in T>): T? = asList().maxWithOrNull(comparator)

public inline fun <T> Array<out T>.minWithOrNull(comparator: Comparator<in T>): T? = asList().minWithOrNull(comparator)

public inline fun <T> Sequence<T>.maxWith(comparator: Comparator<in T>): T = toList().maxWith(comparator)

public inline fun <T> Sequence<T>.minWith(comparator: Comparator<in T>): T = toList().minWith(comparator)

public inline fun <T> Sequence<T>.maxWithOrNull(comparator: Comparator<in T>): T? = toList().maxWithOrNull(comparator)

public inline fun <T> Sequence<T>.minWithOrNull(comparator: Comparator<in T>): T? = toList().minWithOrNull(comparator)
