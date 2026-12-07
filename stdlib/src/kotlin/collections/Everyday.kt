@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.collections

import gokotlin.internal.GoIntrinsic

// The everyday calls of a small program that the first stdlib passes missed (P-24 sweep): `isNotEmpty`, `toList` / `toMutableList` copies, `getOrNull`,
// `takeWhile`, `filterIndexed`, `maxOf` / `minOf` with a selector, `sumOf` on a set. All inline loops; results are new, non-nil collections (ADR-0019).

public inline fun <T> Collection<T>.isNotEmpty(): Boolean = size > 0

public inline fun <K, V> Map<K, V>.isNotEmpty(): Boolean = size > 0

/** The collection, or the result of [defaultValue] when it is empty; `R` is a supertype of the receiver, as in Kotlin (P-79). */
@Suppress("BOUNDS_NOT_ALLOWED_IF_BOUNDED_BY_TYPE_PARAMETER")
public inline fun <C, R> C.ifEmpty(defaultValue: () -> R): R where C : Collection<*>, C : R = if (isEmpty()) defaultValue() else this

/** A copy of the list (the receiver stays the owner of its elements). */
public inline fun <T> List<T>.toList(): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(size)
    for (element in this) {
        result.add(element)
    }
    return result
}

public inline fun <T> List<T>.toMutableList(): MutableList<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(size)
    for (element in this) {
        result.add(element)
    }
    return result
}

public inline fun <T> Set<T>.toMutableSet(): MutableSet<T> {
    val result = mutableSetOf<T>()
    for (element in this) {
        result.add(element)
    }
    return result
}

public inline fun <T> List<T>.getOrNull(index: Int): T? {
    if (index < 0 || index >= size) {
        return null
    }
    return this[index]
}

public inline fun <T> List<T>.takeWhile(predicate: (T) -> Boolean): List<T> {
    val result = mutableListOf<T>()
    for (element in this) {
        if (!predicate(element)) {
            break
        }
        result.add(element)
    }
    return result
}

public inline fun <T> List<T>.filterIndexed(predicate: (index: Int, T) -> Boolean): List<T> {
    val result = mutableListOf<T>()
    for (index in 0 until size) {
        val element = this[index]
        if (predicate(index, element)) {
            result.add(element)
        }
    }
    return result
}

// `maxOf` / `minOf` of a selector: an `Int`, a `Long` and a `Double` overload, as `sumOf`; fail on an empty list (Kotlin: NoSuchElementException).

@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.maxOf(selector: (T) -> Int): Int {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = selector(this[0])
    for (i in 1 until size) {
        val v = selector(this[i])
        if (v > best) {
            best = v
        }
    }
    return best
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.maxOf(selector: (T) -> Long): Long {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = selector(this[0])
    for (i in 1 until size) {
        val v = selector(this[i])
        if (v > best) {
            best = v
        }
    }
    return best
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.maxOf(selector: (T) -> Double): Double {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = selector(this[0])
    for (i in 1 until size) {
        val v = selector(this[i])
        if (v > best) {
            best = v
        }
    }
    return best
}

/** The largest value of [selector], or `null` for an empty list (P-114, Q468). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.maxOfOrNull(selector: (T) -> Int): Int? {
    var result: Int? = null
    if (size > 0) {
        var best = selector(this[0])
        for (i in 1 until size) {
            val v = selector(this[i])
            if (v > best) {
                best = v
            }
        }
        result = best
    }
    return result
}

/** The largest value of [selector], or `null` for an empty list (P-114, Q468). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.maxOfOrNull(selector: (T) -> Long): Long? {
    var result: Long? = null
    if (size > 0) {
        var best = selector(this[0])
        for (i in 1 until size) {
            val v = selector(this[i])
            if (v > best) {
                best = v
            }
        }
        result = best
    }
    return result
}

/** The largest value of [selector], or `null` for an empty list (P-114, Q468). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.maxOfOrNull(selector: (T) -> Double): Double? {
    var result: Double? = null
    if (size > 0) {
        var best = selector(this[0])
        for (i in 1 until size) {
            val v = selector(this[i])
            if (v > best) {
                best = v
            }
        }
        result = best
    }
    return result
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.minOf(selector: (T) -> Int): Int {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = selector(this[0])
    for (i in 1 until size) {
        val v = selector(this[i])
        if (v < best) {
            best = v
        }
    }
    return best
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.minOf(selector: (T) -> Long): Long {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = selector(this[0])
    for (i in 1 until size) {
        val v = selector(this[i])
        if (v < best) {
            best = v
        }
    }
    return best
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.minOf(selector: (T) -> Double): Double {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = selector(this[0])
    for (i in 1 until size) {
        val v = selector(this[i])
        if (v < best) {
            best = v
        }
    }
    return best
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Set<T>.sumOf(selector: (T) -> Int): Int {
    var total = 0
    for (element in this) {
        total += selector(element)
    }
    return total
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Set<T>.sumOf(selector: (T) -> Long): Long {
    var total = 0L
    for (element in this) {
        total += selector(element)
    }
    return total
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Set<T>.sumOf(selector: (T) -> Double): Double {
    var total = 0.0
    for (element in this) {
        total += selector(element)
    }
    return total
}

// `Map.values` is a `Collection` (a Go slice): the calls a `List` has for it.

public inline fun <T> Collection<T>.toList(): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(size)
    for (element in this) {
        result.add(element)
    }
    return result
}

/** Sorted copy; the receiver is not changed (`m.values.sorted()`). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedOrdered(\$0)", unorderedTarget = "`github.com/CaspianVahagn/gokotlin/rt`.Sorted(\$0)")
public fun <T : Comparable<T>> Collection<T>.sorted(): List<T>

/** NaN last, as Kotlin. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Sorted(\$0)")
public fun Collection<Double>.sorted(): List<Double>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Sorted(\$0)")
public fun Collection<Float>.sorted(): List<Float>
