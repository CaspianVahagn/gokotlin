@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "UNINITIALIZED_VARIABLE")

package kotlin.collections

import gokotlin.internal.GoIntrinsic
import gokotlin.internal.checkRange
import gokotlin.internal.checkWindowSizeStep
import kotlin.compareValues
import kotlin.contracts.contract
import kotlin.ranges.sizeHint

// The reading functions of a `List` that use an index or `len` (P-498); the ones that only walk are in Iterables.kt. An array runs them over `asList()`.

public inline fun <T> List<T>.singleOrNull(): T? = if (size == 1) this[0] else null

public inline fun <T> List<T>.getOrElse(index: Int, defaultValue: (Int) -> T): T = if (index >= 0 && index < size) this[index] else defaultValue(index)

public inline fun <T> List<T>.elementAtOrElse(index: Int, defaultValue: (Int) -> T): T = if (index >= 0 && index < size) this[index] else defaultValue(index)

public inline fun <T> List<T>.elementAtOrNull(index: Int): T? = getOrNull(index)

public inline fun <T> List<T>.findLast(predicate: (T) -> Boolean): T? = lastOrNull(predicate)

public inline fun <T> List<T>.indexOfLast(predicate: (T) -> Boolean): Int {
    var found = -1
    for (i in size - 1 downTo 0) {
        if (predicate(this[i])) {
            found = i
            break
        }
    }
    return found
}

/** The last elements for which [predicate] holds, in order. */
public inline fun <T> List<T>.takeLastWhile(predicate: (T) -> Boolean): List<T> {
    var start = size
    while (start > 0 && predicate(this[start - 1])) {
        start--
    }
    return copyRange(start, size)
}

public inline fun <T> List<T>.dropLastWhile(predicate: (T) -> Boolean): List<T> {
    var end = size
    while (end > 0 && predicate(this[end - 1])) {
        end--
    }
    return copyRange(0, end)
}

/** The elements at [indices], a range or a collection of indices. */
public inline fun <T> List<T>.slice(indices: Iterable<Int>): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(sizeHint(indices))
    for (index in indices) {
        result.add(this[index])
    }
    return result
}

/** A new list in reverse order. A `List` cannot be changed, so the copy is what Kotlin's view shows. */
public inline fun <T> List<T>.asReversed(): List<T> = reversed()

@Deprecated("a live `asReversed()` of a MutableList does not exist (ADR-0004); use `reversed()` for a copy, or walk the indices downwards", level = DeprecationLevel.ERROR)
public fun <T> MutableList<T>.asReversed(): MutableList<T>

public inline fun <T, R> List<T>.foldRight(initial: R, operation: (T, acc: R) -> R): R {
    var accumulator = initial
    for (i in size - 1 downTo 0) {
        accumulator = operation(this[i], accumulator)
    }
    return accumulator
}

public inline fun <T, R> List<T>.foldRightIndexed(initial: R, operation: (index: Int, T, acc: R) -> R): R {
    var accumulator = initial
    for (i in size - 1 downTo 0) {
        accumulator = operation(i, this[i], accumulator)
    }
    return accumulator
}

public inline fun <S, T : S> List<T>.reduceRight(operation: (T, acc: S) -> S): S {
    if (isEmpty()) {
        panicUnsupportedOperation("Empty list can't be reduced.")
    }
    var accumulator: S = this[size - 1]
    for (i in size - 2 downTo 0) {
        accumulator = operation(this[i], accumulator)
    }
    return accumulator
}

public inline fun <S, T : S> List<T>.reduceRightIndexed(operation: (index: Int, T, acc: S) -> S): S {
    if (isEmpty()) {
        panicUnsupportedOperation("Empty list can't be reduced.")
    }
    var accumulator: S = this[size - 1]
    for (i in size - 2 downTo 0) {
        accumulator = operation(i, this[i], accumulator)
    }
    return accumulator
}

public inline fun <S, T : S> List<T>.reduceRightOrNull(operation: (T, acc: S) -> S): S? {
    var result: S? = null
    if (!isEmpty()) {
        var accumulator: S = this[size - 1]
        for (i in size - 2 downTo 0) {
            accumulator = operation(this[i], accumulator)
        }
        result = accumulator
    }
    return result
}

public inline fun <T, R> List<T>.zipWithNext(transform: (a: T, b: T) -> R): List<R> {
    val result = mutableListOf<R>()
    result.ensureCapacity(if (size > 1) size - 1 else 0)
    for (i in 0 until size - 1) {
        result.add(transform(this[i], this[i + 1]))
    }
    return result
}

public inline fun <T> List<T>.zipWithNext(): List<Pair<T, T>> = zipWithNext { a, b -> Pair(a, b) }

public inline fun <T, R> List<T>.chunked(size: Int, transform: (List<T>) -> R): List<R> = windowed(size, size, true, transform)

/** Windows of [size] elements, each [step] after the one before; with [partialWindows] the shorter ones at the end as well. */
public inline fun <T> List<T>.windowed(size: Int, step: Int, partialWindows: Boolean = false): List<List<T>> = windowed(size, step, partialWindows) { it }

public inline fun <T, R> List<T>.windowed(size: Int, step: Int = 1, partialWindows: Boolean = false, transform: (List<T>) -> R): List<R> {
    checkWindowSizeStep(size, step)
    val result = mutableListOf<R>()
    var start = 0
    while (start >= 0 && start < this.size) {
        var end = this.size
        if (size <= this.size - start) {
            end = start + size
        } else if (!partialWindows) {
            break
        }
        result.add(transform(copyRange(start, end)))
        start += step
    }
    return result
}

// ------------------------------------------------------------ binary search (P-498): the loop of Kotlin's, so equal elements give the same index

/** The index of an element the [comparison] says 0 for, else `-(insertion point) - 1`. */
public inline fun <T> List<T>.binarySearch(fromIndex: Int = 0, toIndex: Int = size, comparison: (T) -> Int): Int {
    checkRange(fromIndex, toIndex, size)
    var low = fromIndex
    var high = toIndex - 1
    var found = -1
    while (low <= high) {
        val mid = (low + high) / 2
        val order = comparison(this[mid])
        if (order < 0) {
            low = mid + 1
        } else if (order > 0) {
            high = mid - 1
        } else {
            found = mid
            break
        }
    }
    return if (found >= 0) found else -(low + 1)
}

public inline fun <T : Comparable<T>> List<T>.binarySearch(element: T, fromIndex: Int = 0, toIndex: Int = size): Int =
    binarySearch(fromIndex, toIndex) { if (it < element) -1 else if (it > element) 1 else 0 }

/** As `compareTo` orders: NaN is the largest. */
public inline fun List<Double>.binarySearch(element: Double, fromIndex: Int = 0, toIndex: Int = size): Int =
    binarySearch(fromIndex, toIndex) { it.compareTo(element) }

public inline fun List<Float>.binarySearch(element: Float, fromIndex: Int = 0, toIndex: Int = size): Int =
    binarySearch(fromIndex, toIndex) { it.compareTo(element) }

/** P-860: a list without elements; the call ends in [element]. */
public inline fun List<Nothing>.binarySearch(element: Nothing, fromIndex: Int = 0, toIndex: Int = size): Int = element

/** A list with `null`s, sorted as `compareValues` orders: `null` first. */
public inline fun <T : Comparable<T>> List<T?>.binarySearch(element: T?, fromIndex: Int = 0, toIndex: Int = size): Int =
    binarySearch(fromIndex, toIndex) { compareValues(it, element) }

public inline fun <T> List<T>.binarySearch(element: T, comparator: Comparator<in T>, fromIndex: Int = 0, toIndex: Int = size): Int =
    binarySearch(fromIndex, toIndex) { comparator.compare(it, element) }

public inline fun <T, K : Comparable<K>> List<T>.binarySearchBy(key: K?, fromIndex: Int = 0, toIndex: Int = size, crossinline selector: (T) -> K?): Int =
    binarySearch(fromIndex, toIndex) { compareValues(selector(it), key) }

// ------------------------------------------------------------ null

public inline fun <T> Collection<T>?.isNullOrEmpty(): Boolean {
    contract { returns(false) implies (this@isNullOrEmpty != null) }
    return this == null || this.isEmpty()
}

public inline fun <K, V> MapLike<K, V>?.isNullOrEmpty(): Boolean {
    contract { returns(false) implies (this@isNullOrEmpty != null) }
    return this == null || this.isEmpty()
}

/** The elements that are not `null`. */
public inline fun <T : Any> listOfNotNull(vararg elements: T?): List<T> {
    val result = mutableListOf<T>()
    for (element in elements) {
        if (element != null) {
            result.add(element!!)
        }
    }
    return result
}

public inline fun <T : Any> listOfNotNull(element: T?): List<T> = if (element != null) listOf(element!!) else emptyList()
