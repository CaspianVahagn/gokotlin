@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.collections

import gokotlin.internal.GoIntrinsic

// The everyday calls of a small program that the first stdlib passes missed (P-24 sweep): `isNotEmpty`, `toList` / `toMutableList` copies, `getOrNull`,
// `filterIndexed`, `maxOf` / `minOf` with a selector of a `List`; the forms for every other collection are in Iterables.kt (P-497). Inline loops, the copies one
// `append` (P-197); results are new, non-nil collections (ADR-0019).

public inline fun <T> Collection<T>.isNotEmpty(): Boolean = size > 0

public inline fun <K, V> MapLike<K, V>.isNotEmpty(): Boolean = size > 0

/** The collection, or the result of [defaultValue] when it is empty; `R` is a supertype of the receiver, as in Kotlin (P-79). */
@Suppress("BOUNDS_NOT_ALLOWED_IF_BOUNDED_BY_TYPE_PARAMETER")
public inline fun <C, R> C.ifEmpty(defaultValue: () -> R): R where C : Collection<*>, C : R = if (isEmpty()) defaultValue() else this

/** The same for a map (P-497). */
@Suppress("BOUNDS_NOT_ALLOWED_IF_BOUNDED_BY_TYPE_PARAMETER")
public inline fun <M, R> M.ifEmpty(defaultValue: () -> R): R where M : MapLike<*, *>, M : R = if (isEmpty()) defaultValue() else this

/**
 * A copy of the list: a new slice with its own backing array, so a change of the copy is not seen by the receiver and the reverse (P-197). It is
 * `append([]T{}, xs...)`, the body of `slices.Clone` without its nil case: the copy of a nil Go slice (an empty `List` from Go, ADR-0019) is an empty,
 * non-nil list, as every list the program makes (JSON `[]`, not `null`).
 */
@GoIntrinsic("append([]\$T0{}, \$0...)")
public fun <T> List<T>.toList(): List<T>

/** A copy of the list as a new `MutableList` (P-197): the slice of [toList]; a local that stays a bare slice (ADR-0004) is that slice, any other holder its box. */
@GoIntrinsic("&append([]\$T0{}, \$0...)")
public fun <T> List<T>.toMutableList(): MutableList<T>

public inline fun <T> List<T>.getOrNull(index: Int): T? {
    if (index >= 0 && index < size) {
        return this[index]
    }
    return null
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
// The `Double` forms fold with `maxOf` / `minOf` (Go's `max` / `min`), as Kotlin: a NaN makes the result NaN, -0.0 is less than 0.0 (P-344).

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
        best = maxOf(best, v)
    }
    return best
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.maxOf(selector: (T) -> Float): Float {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = selector(this[0])
    for (i in 1 until size) {
        val v = selector(this[i])
        best = maxOf(best, v)
    }
    return best
}

/** The largest value of [selector], or `null` for an empty list (P-114, Q468). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.maxOfOrNull(selector: (T) -> Int): Int? {
    return if (isEmpty()) {
        null
    } else {
        var best = selector(this[0])
        for (i in 1 until size) {
            val v = selector(this[i])
            if (v > best) {
                best = v
            }
        }
        best
    }
}

/** The largest value of [selector], or `null` for an empty list (P-114, Q468). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.maxOfOrNull(selector: (T) -> Long): Long? {
    return if (isEmpty()) {
        null
    } else {
        var best = selector(this[0])
        for (i in 1 until size) {
            val v = selector(this[i])
            if (v > best) {
                best = v
            }
        }
        best
    }
}

/** The largest value of [selector], or `null` for an empty list (P-114, Q468). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.maxOfOrNull(selector: (T) -> Double): Double? {
    return if (isEmpty()) {
        null
    } else {
        var best = selector(this[0])
        for (i in 1 until size) {
            val v = selector(this[i])
            best = maxOf(best, v)
        }
        best
    }
}

/** The largest value of [selector], or `null` for an empty list (P-114, Q468). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.maxOfOrNull(selector: (T) -> Float): Float? {
    return if (isEmpty()) {
        null
    } else {
        var best = selector(this[0])
        for (i in 1 until size) {
            val v = selector(this[i])
            best = maxOf(best, v)
        }
        best
    }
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
        best = minOf(best, v)
    }
    return best
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.minOf(selector: (T) -> Float): Float {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = selector(this[0])
    for (i in 1 until size) {
        val v = selector(this[i])
        best = minOf(best, v)
    }
    return best
}

// `Map.values` is a `Collection` (a Go slice): the calls a `List` has for it.

/** A copy (`m.values.toList()`), as [List.toList] (P-197). */
@GoIntrinsic("append([]\$T0{}, \$0...)")
public fun <T> Collection<T>.toList(): List<T>

/** Sorted copy; the receiver is not changed (`m.values.sorted()`). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedOrdered(\$0)", unorderedTarget = "`github.com/CaspianVahagn/gokotlin/rt`.Sorted(\$0)")
public fun <T : Comparable<T>> Collection<T>.sorted(): List<T>

/** NaN last, as Kotlin. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Sorted(\$0)")
public fun Collection<Double>.sorted(): List<Double>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Sorted(\$0)")
public fun Collection<Float>.sorted(): List<Float>

/** Destructuring of a `List` (`val (a, b) = list`, Q610): the element at index 0..4 (Kotlin's `component1()`..`component5()`); a shorter list is a Go panic. */
public inline operator fun <T> List<T>.component1(): T = this[0]

public inline operator fun <T> List<T>.component2(): T = this[1]

public inline operator fun <T> List<T>.component3(): T = this[2]

public inline operator fun <T> List<T>.component4(): T = this[3]

public inline operator fun <T> List<T>.component5(): T = this[4]

/** The list, or an empty list for null. */
public inline fun <T> List<T>?.orEmpty(): List<T> = this ?: emptyList()

/** The collection, or an empty list for null. */
public inline fun <T> Collection<T>?.orEmpty(): Collection<T> = this ?: emptyList()

/** The set, or an empty set for null. */
public inline fun <T> Set<T>?.orEmpty(): Set<T> = this ?: emptySet()

/** The map, or an empty map for null. */
public inline fun <K, V> Map<K, V>?.orEmpty(): Map<K, V> = this ?: emptyMap()
