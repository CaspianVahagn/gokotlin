@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.ranges

import gokotlin.internal.GoIntrinsic

// `coerceIn` / `coerceAtLeast` / `coerceAtMost` (S2-10): inline comparisons. A `min` above the `max` of `coerceIn` throws IllegalArgumentException with
// Kotlin's message (P-474, ADR-0059): [checkRange] is one call of rt, which no Go code is written for when both limits are constants in the right order.

public inline fun Int.coerceAtLeast(minimumValue: Int): Int = if (this < minimumValue) minimumValue else this

public inline fun Int.coerceAtMost(maximumValue: Int): Int = if (this > maximumValue) maximumValue else this

public inline fun Int.coerceIn(minimumValue: Int, maximumValue: Int): Int {
    checkRange(minimumValue, maximumValue)
    return if (this < minimumValue) minimumValue else if (this > maximumValue) maximumValue else this
}

public inline fun Long.coerceAtLeast(minimumValue: Long): Long = if (this < minimumValue) minimumValue else this

public inline fun Long.coerceAtMost(maximumValue: Long): Long = if (this > maximumValue) maximumValue else this

public inline fun Long.coerceIn(minimumValue: Long, maximumValue: Long): Long {
    checkRange(minimumValue, maximumValue)
    return if (this < minimumValue) minimumValue else if (this > maximumValue) maximumValue else this
}

public inline fun Double.coerceAtLeast(minimumValue: Double): Double = if (this < minimumValue) minimumValue else this

public inline fun Double.coerceAtMost(maximumValue: Double): Double = if (this > maximumValue) maximumValue else this

public inline fun Double.coerceIn(minimumValue: Double, maximumValue: Double): Double {
    checkRange(minimumValue, maximumValue)
    return if (this < minimumValue) minimumValue else if (this > maximumValue) maximumValue else this
}

// P-650: `Float` too: the generic forms compare by `compareTo`, Kotlin's `Float` functions as IEEE (`(-0f).coerceAtLeast(0f)` is `-0.0`)

public inline fun Float.coerceAtLeast(minimumValue: Float): Float = if (this < minimumValue) minimumValue else this

public inline fun Float.coerceAtMost(maximumValue: Float): Float = if (this > maximumValue) maximumValue else this

public inline fun Float.coerceIn(minimumValue: Float, maximumValue: Float): Float {
    checkRange(minimumValue, maximumValue)
    return if (this < minimumValue) minimumValue else if (this > maximumValue) maximumValue else this
}

// The generic forms for any `Comparable` (P-10, Q84): `String`, a class of the program that implements `Comparable`. The `Int`, `Long`, `Double` and `Float`
// functions above are the more specific overloads; the comparison of a `T : Comparable<T>` is `compareTo` (`rt.Compare` at run time, ADR-0003).

public inline fun <T : Comparable<T>> T.coerceAtLeast(minimumValue: T): T = if (this < minimumValue) minimumValue else this

public inline fun <T : Comparable<T>> T.coerceAtMost(maximumValue: T): T = if (this > maximumValue) maximumValue else this

public inline fun <T : Comparable<T>> T.coerceIn(minimumValue: T, maximumValue: T): T {
    checkComparableRange(minimumValue, maximumValue)
    return if (this < minimumValue) minimumValue else if (this > maximumValue) maximumValue else this
}

/** `rt.CheckRange`: panics when [maximumValue] is below [minimumValue] by Go's `<` (a NaN limit is no empty range, as in Kotlin). `Int`, `Long`, `Double`, `Float`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CheckRange(\$0, \$1)", statement = true)
@PublishedApi
internal fun <T : Comparable<T>> checkRange(minimumValue: T, maximumValue: T)

/** `rt.CheckRangeOf`: the same for any `Comparable`, by `compareTo`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CheckRangeOf(\$0, \$1)", statement = true)
@PublishedApi
internal fun <T : Comparable<T>> checkComparableRange(minimumValue: T, maximumValue: T)

// P-503: the forms that take a range. The range is written at the call or is a local `val` (a range is no value).

public inline fun Int.coerceIn(range: IntRange): Int {
    if (range.isEmpty()) {
        throw IllegalArgumentException("Cannot coerce value to an empty range: $range.")
    }
    return if (this < range.first) range.first else if (this > range.last) range.last else this
}

public inline fun Long.coerceIn(range: LongRange): Long {
    if (range.isEmpty()) {
        throw IllegalArgumentException("Cannot coerce value to an empty range: $range.")
    }
    return if (this < range.first) range.first else if (this > range.last) range.last else this
}

/** P-650: a range of `Double` compares as `<` of two Doubles does (IEEE), not by `compareTo`: `(-0.0).coerceIn(0.0..1.0)` is `-0.0`. */
public inline fun Double.coerceIn(range: ClosedFloatingPointRange<Double>): Double {
    if (range.isEmpty()) {
        throw IllegalArgumentException("Cannot coerce value to an empty range: $range.")
    }
    return if (this < range.start) range.start else if (this > range.endInclusive) range.endInclusive else this
}

/** As for a `Double`. */
public inline fun Float.coerceIn(range: ClosedFloatingPointRange<Float>): Float {
    if (range.isEmpty()) {
        throw IllegalArgumentException("Cannot coerce value to an empty range: $range.")
    }
    return if (this < range.start) range.start else if (this > range.endInclusive) range.endInclusive else this
}

public inline fun <T : Comparable<T>> T.coerceIn(range: ClosedRange<T>): T {
    if (range.isEmpty()) {
        throw IllegalArgumentException("Cannot coerce value to an empty range: $range.")
    }
    return if (this < range.start) range.start else if (this > range.endInclusive) range.endInclusive else this
}
