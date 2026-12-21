@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.ranges

import gokotlin.internal.GoIntrinsic

// P-123 (Q435): the collection functions of a range written out (`(1..5).map { }`, `(0 until n).toList()`, `(1..10 step 2).filter { }`) are counting loops. A range is
// never a value (ReturnableBlocks puts the range expression into the `for` of the inlined body, ForLoopsLowering makes the Go loop); a range kept in a
// variable and used as a collection is reported as unsupported. Generated once from a table per element type; edit by hand from here on.

/** Marker: ForLoopsLowering replaces `progressionCount(a..b)` by the number of elements of the range written there ([rangeLen], or a constant); the capacity hint of `map` and `toList`. */
public fun progressionCount(p: IntProgression): Int
public fun progressionCount(p: LongProgression): Int

/** `rt.RangeLen`: the number of elements from [first] to [last] by [step] (negative: downwards), 0 when empty; also `count()` of a range value (P-440). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.RangeLen(\$0, \$1, \$2)")
public fun rangeLen(first: Int, last: Int, step: Int): Int
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.RangeLen(\$0, \$1, \$2)")
public fun rangeLen(first: Long, last: Long, step: Long): Int
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.RangeLen(\$0, \$1, \$2)")
public fun rangeLen(first: Char, last: Char, step: Int): Int

/**
 * P-440: `rt.ProgressionLast`, Kotlin's `getProgressionLastElement`: the last element of [first], [first] + [step], ... that does not pass [last] ([step] < 0: downwards).
 * RangeValueLowering calls it for `last` of a stepped range whose bounds are not constants (`(0 until n step 3).last`); [step] is a constant there.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ProgressionLast(\$0, \$1, \$2)")
public fun progressionLast(first: Int, last: Int, step: Int): Int
// the Go type is named: with bounds that are constant expressions (`Long.MAX_VALUE - 10`) Go would infer `int`
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ProgressionLast[int64](\$0, \$1, \$2)")
public fun progressionLast(first: Long, last: Long, step: Long): Long
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ProgressionLast(\$0, \$1, \$2)")
public fun progressionLast(first: Char, last: Char, step: Int): Char

public inline fun <R> IntProgression.map(transform: (Int) -> R): List<R> {
    val result = mutableListOf<R>()
    result.ensureCapacity(progressionCount(this))
    for (i in this) {
        result.add(transform(i))
    }
    return result
}

public inline fun IntProgression.toList(): List<Int> {
    val result = mutableListOf<Int>()
    result.ensureCapacity(progressionCount(this))
    for (i in this) {
        result.add(i)
    }
    return result
}

public inline fun IntProgression.filter(predicate: (Int) -> Boolean): List<Int> {
    val result = mutableListOf<Int>()
    for (i in this) {
        if (predicate(i)) {
            result.add(i)
        }
    }
    return result
}

public inline fun IntProgression.forEach(action: (Int) -> Unit) {
    for (i in this) {
        action(i)
    }
}

public inline fun IntProgression.sum(): Int {
    var total = 0
    for (i in this) {
        total += i
    }
    return total
}

public inline fun <R> LongProgression.map(transform: (Long) -> R): List<R> {
    val result = mutableListOf<R>()
    result.ensureCapacity(progressionCount(this))
    for (i in this) {
        result.add(transform(i))
    }
    return result
}

public inline fun LongProgression.toList(): List<Long> {
    val result = mutableListOf<Long>()
    result.ensureCapacity(progressionCount(this))
    for (i in this) {
        result.add(i)
    }
    return result
}

public inline fun LongProgression.filter(predicate: (Long) -> Boolean): List<Long> {
    val result = mutableListOf<Long>()
    for (i in this) {
        if (predicate(i)) {
            result.add(i)
        }
    }
    return result
}

public inline fun LongProgression.forEach(action: (Long) -> Unit) {
    for (i in this) {
        action(i)
    }
}

public inline fun LongProgression.sum(): Long {
    var total = 0L
    for (i in this) {
        total += i
    }
    return total
}

public inline fun <R> CharProgression.map(transform: (Char) -> R): List<R> {
    val result = mutableListOf<R>()
    for (c in this) {
        result.add(transform(c))
    }
    return result
}

public inline fun CharProgression.toList(): List<Char> {
    val result = mutableListOf<Char>()
    for (c in this) {
        result.add(c)
    }
    return result
}

public inline fun CharProgression.filter(predicate: (Char) -> Boolean): List<Char> {
    val result = mutableListOf<Char>()
    for (c in this) {
        if (predicate(c)) {
            result.add(c)
        }
    }
    return result
}

public inline fun CharProgression.forEach(action: (Char) -> Unit) {
    for (c in this) {
        action(c)
    }
}
