@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.collections

import gokotlin.internal.AsksElements
import gokotlin.internal.GoIntrinsic
import gokotlin.internal.checkChunkSize
import gokotlin.internal.checkElementCount
import gokotlin.internal.checkWindowSize
import gokotlin.internal.getOrZero
import kotlin.sequences.Sequence
import kotlin.sequences.toList

// Collection transforms (S2-04) of a `List<T>` (a Go slice, ADR-0004) that use an index, the size or a Go call; the transforms that only walk are written once, for every
// collection, in Iterables.kt (P-497, ADR-0064). Each operator is an ordinary Kotlin `inline` function: the backend inlines it, every stage is a plain Go loop and no lambda or
// function call remains. Results are new lists (copy semantics, also for `take` / `drop`). The type parameters are plain: `InlinePhase` makes the inliner substitute them (S3-23).

/** Reserves room for [additional] more elements without changing the length (`slices.Grow`), so a loop of `add`s does not regrow. */
@GoIntrinsic("slices.Grow(\$0, \$1)", into = "\$0")
public fun <E> MutableList<E>.ensureCapacity(additional: Int)

/** A new list holding the elements of [list] followed by [element]; [list] itself is not changed (`append` writes past its length only). */
@GoIntrinsic("append(\$0, \$1)")
public fun <E> listWithAppended(list: List<E>, element: E): List<E>

/** Sorted copy (`rt.SortedOrdered`: `slices.Sorted` would give a nil slice for an empty list, which is a `null`, ADR-0019); the receiver is not changed. Elements must be a Go ordered type (numbers, `String`). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedOrdered(\$0)", unorderedTarget = "`github.com/CaspianVahagn/gokotlin/rt`.Sorted(\$0)")
public fun <T : Comparable<T>> List<T>.sorted(): List<T>

/** `Double` order is Kotlin's: NaN last (`rt.Sorted` compares with `rt.Compare`; `slices.Sort` would put NaN first, Q206). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Sorted(\$0)")
public fun List<Double>.sorted(): List<Double>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Sorted(\$0)")
public fun List<Float>.sorted(): List<Float>

/** P-860: a list without elements is a `List<Double>` and a `List<Float>` at once; the overload for `Nothing` decides. The same for each function of this family. */
public inline fun List<Nothing>.sorted(): List<Nothing> = toList()

/** Copy sorted the greatest first (stable); the receiver is not changed. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedDescendingOrdered(\$0)", unorderedTarget = "`github.com/CaspianVahagn/gokotlin/rt`.SortedDescending(\$0)")
public fun <T : Comparable<T>> List<T>.sortedDescending(): List<T>

/** NaN comes first, as in Kotlin. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedDescending(\$0)")
public fun List<Double>.sortedDescending(): List<Double>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedDescending(\$0)")
public fun List<Float>.sortedDescending(): List<Float>

public inline fun List<Nothing>.sortedDescending(): List<Nothing> = toList()

/** The elements of a set in order, as a list (`m.keys.sorted()` is the keys of a map in order). Go's map order is random, this is the way to a stable one. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedKeys(\$0)", unorderedTarget = "`github.com/CaspianVahagn/gokotlin/rt`.SortedKeysFunc(\$0)")
public fun <T : Comparable<T>> Set<T>.sorted(): List<T>

/** NaN last, as Kotlin. */
public inline fun Set<Double>.sorted(): List<Double> = toList().sorted()

public inline fun Set<Float>.sorted(): List<Float> = toList().sorted()

public inline fun Set<Nothing>.sorted(): List<Nothing> = toList()

public inline fun <T> List<T>.forEachIndexed(action: (index: Int, T) -> Unit) {
    for (index in 0 until size) {
        action(index, this[index])
    }
}

public inline fun <T, R> List<T>.mapIndexed(transform: (index: Int, T) -> R): List<R> {
    val result = mutableListOf<R>()
    result.ensureCapacity(size)
    for (index in 0 until size) {
        result.add(transform(index, this[index]))
    }
    return result
}

/** A copy of the list (`append([]T{}, xs...)`, never nil, P-204). Stdlib-internal: the sorted* functions sort the copy. */
@GoIntrinsic("append(\$R{}, \$0...)")
public fun <T> List<T>.cloneForSort(): List<T>

/** Sorts a list in place, stably (`slices.SortStableFunc`). Stdlib-internal: only ever called on a fresh copy, a `List` is read-only for the program. */
@GoIntrinsic("slices.SortStableFunc(\$0, \$1)", statement = true)
public fun <T> List<T>.sortStableInPlace(comparator: (T, T) -> Int)

/** As [sortStableInPlace] for a [Comparator] value (P-129): its method value is the func. */
@GoIntrinsic("slices.SortStableFunc(\$0, \$1.Compare)", statement = true)
public fun <T> List<T>.sortStableInPlaceWith(comparator: Comparator<in T>)

/** The elements ordered by [comparator] (P-114, Q468, P-121): a stable sort (`slices.SortStableFunc`) of a copy, so elements it calls equal keep their order and the receiver is unchanged. */
public inline fun <T> List<T>.sortedWith(comparator: Comparator<in T>): List<T> {
    val result = cloneForSort()
    result.sortStableInPlaceWith(comparator)
    return result
}

/** The elements ordered by the value of [selector], smallest first; stable (equal keys keep their order), the receiver is unchanged. */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> List<T>.sortedBy(crossinline selector: (T) -> K): List<T> {
    val result = cloneForSort()
    result.sortStableInPlace { a, b ->
        val x = selector(a)
        val y = selector(b)
        if (x < y) -1 else if (x > y) 1 else 0
    }
    return result
}

/** As [sortedBy], with the elements of larger keys first; equal keys keep their order. */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> List<T>.sortedByDescending(crossinline selector: (T) -> K): List<T> {
    val result = cloneForSort()
    result.sortStableInPlace { a, b ->
        val x = selector(a)
        val y = selector(b)
        if (x > y) -1 else if (x < y) 1 else 0
    }
    return result
}

/** As [sortedBy] for a `Double` key: NaN is the largest key, -0.0 is less than 0.0 (P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.sortedBy(crossinline selector: (T) -> Double): List<T> {
    val result = cloneForSort()
    result.sortStableInPlace { a, b -> selector(a).compareTo(selector(b)) }
    return result
}

/** As [sortedByDescending] for a `Double` key: NaN is the largest key (P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.sortedByDescending(crossinline selector: (T) -> Double): List<T> {
    val result = cloneForSort()
    result.sortStableInPlace { a, b -> selector(b).compareTo(selector(a)) }
    return result
}

/** As [sortedBy] for a `Float` key: NaN is the largest key, -0.0 is less than 0.0 (P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.sortedBy(crossinline selector: (T) -> Float): List<T> {
    val result = cloneForSort()
    result.sortStableInPlace { a, b -> selector(a).compareTo(selector(b)) }
    return result
}

/** As [sortedByDescending] for a `Float` key: NaN is the largest key (P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.sortedByDescending(crossinline selector: (T) -> Float): List<T> {
    val result = cloneForSort()
    result.sortStableInPlace { a, b -> selector(b).compareTo(selector(a)) }
    return result
}

/** As [sortedBy] for a key that may be null (P-502): null is the smallest key, as Kotlin's `compareValues` orders. */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> List<T>.sortedBy(crossinline selector: (T) -> K?): List<T> {
    val result = cloneForSort()
    result.sortStableInPlace { a, b -> compareValues(selector(a), selector(b)) }
    return result
}

/** As [sortedByDescending] for a key that may be null (P-502): null is the smallest key, as Kotlin's `compareValues` orders. */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> List<T>.sortedByDescending(crossinline selector: (T) -> K?): List<T> {
    val result = cloneForSort()
    result.sortStableInPlace { a, b -> compareValues(selector(b), selector(a)) }
    return result
}

public inline fun <T> List<T>.reversed(): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(size)
    for (i in 0 until size) {
        result.add(this[size - 1 - i])
    }
    return result
}

/** A negative [n] throws `IllegalArgumentException` (P-484), as in Kotlin; so for `drop`, `takeLast` and `dropLast`. */
public inline fun <T> List<T>.take(n: Int): List<T> {
    checkElementCount(n)
    val end = if (n < size) n else size
    val result = mutableListOf<T>()
    result.ensureCapacity(end)
    for (i in 0 until end) {
        result.add(this[i])
    }
    return result
}

public inline fun <T> List<T>.drop(n: Int): List<T> {
    checkElementCount(n)
    val start = if (n < size) n else size
    val result = mutableListOf<T>()
    result.ensureCapacity(size - start)
    for (i in start until size) {
        result.add(this[i])
    }
    return result
}

public inline fun <T> List<T>.takeLast(n: Int): List<T> {
    checkElementCount(n)
    val start = if (n < size) size - n else 0
    val result = mutableListOf<T>()
    result.ensureCapacity(size - start)
    for (i in start until size) {
        result.add(this[i])
    }
    return result
}

public inline fun <T> List<T>.dropLast(n: Int): List<T> {
    checkElementCount(n)
    val end = if (n < size) size - n else 0
    val result = mutableListOf<T>()
    result.ensureCapacity(end)
    for (i in 0 until end) {
        result.add(this[i])
    }
    return result
}

/**
 * The elements from [fromIndex] (inclusive) to [toIndex] (exclusive) over the same memory, as on the JVM (P-231, GK-057): the full slice expression `xs[from:to:to]`,
 * whose capacity ends at [toIndex], so an `append` to it (a `MutableList` made from it) always copies and never writes into the source. A change of an element of a
 * `MutableList` source shows in the view while the source is not regrown; a bound outside `0..size` is a Go slice-bounds panic, which is an
 * `IndexOutOfBoundsException`; `from > to` throws `IllegalArgumentException` (P-484). The result is a read-only `List`, also for a `MutableList` receiver.
 */
@GoIntrinsic("\$0[\$1:\$2:\$2]")
public fun <T> List<T>.subList(fromIndex: Int, toIndex: Int): List<T>

/** `xs + element`: a new list; the element is appended after the elements of `xs`. */
public inline operator fun <T> List<T>.plus(element: T): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(size + 1)
    for (x in this) {
        result.add(x)
    }
    result.add(element)
    return result
}

/** `xs + ys` for a list: a new list with the elements of both. Kotlin's `plus(Iterable)` wins over `plus(element)` when the argument is a collection of `T`. */
public inline operator fun <T> List<T>.plus(elements: List<T>): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(size + elements.size)
    for (x in this) {
        result.add(x)
    }
    for (x in elements) {
        result.add(x)
    }
    return result
}

/** `xs + elements` for a class of the program that implements `Iterable` (a list and a set have forms of their own, so no wrapper is made for them): the elements follow in the order of their iterator. */
public inline operator fun <T> List<T>.plus(elements: Iterable<T>): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(size)
    for (x in this) {
        result.add(x)
    }
    for (x in elements) {
        result.add(x)
    }
    return result
}

/** `xs + array`: a new list with the elements of the array appended. `Array<out T>` as in Kotlin: a `vararg` is one (P-466). */
public inline operator fun <T> List<T>.plus(elements: Array<out T>): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(size + elements.size)
    for (x in this) {
        result.add(x)
    }
    for (x in elements) {
        result.add(x)
    }
    return result
}

/** `xs - ys`: a new list without the elements that are in [elements] (every occurrence, as Kotlin's `minus(Iterable)`). */
public inline operator fun <T> List<T>.minus(elements: List<T>): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(size)
    for (x in this) {
        if (!elements.contains(x)) {
            result.add(x)
        }
    }
    return result
}

/** `xs - elements` for any other `Iterable` (a `Collection`, `m.values`, a class of the program): without every occurrence of its elements (Q1142). */
public inline operator fun <T> List<T>.minus(elements: Iterable<T>): List<T> {
    val other = elements.toList()
    val result = mutableListOf<T>()
    result.ensureCapacity(size)
    for (x in this) {
        if (!other.contains(x)) {
            result.add(x)
        }
    }
    return result
}

/** `set + element`: a new set with the element added. */
public inline operator fun <T> SetLike<T>.plus(element: T): Set<T> {
    val result = mutableSetOf<T>()
    for (x in this) {
        result.add(x)
    }
    result.add(element)
    return result
}

/** `set + elements`: a new set with the elements of both. (A `Set` is a Go map and is not an `Iterable` in Go, so there is one form per argument type.) */
public inline operator fun <T> SetLike<T>.plus(elements: Set<T>): Set<T> {
    val result = mutableSetOf<T>()
    for (x in this) {
        result.add(x)
    }
    for (x in elements) {
        result.add(x)
    }
    return result
}

/** `set + list`: a new set with the elements of both. */
public inline operator fun <T> SetLike<T>.plus(elements: List<T>): Set<T> {
    val result = mutableSetOf<T>()
    for (x in this) {
        result.add(x)
    }
    for (x in elements) {
        result.add(x)
    }
    return result
}

/** `set + elements` for any other `Iterable`: a new set with the elements of both (Q1142). */
public inline operator fun <T> SetLike<T>.plus(elements: Iterable<T>): Set<T> {
    val result = mutableSetOf<T>()
    for (x in this) {
        result.add(x)
    }
    for (x in elements) {
        result.add(x)
    }
    return result
}

/** `set - list`: a new set without the elements of the list (Q1142). */
public inline operator fun <T> SetLike<T>.minus(elements: List<T>): Set<T> {
    val result = mutableSetOf<T>()
    for (x in this) {
        if (!elements.contains(x)) {
            result.add(x)
        }
    }
    return result
}

/** `set - elements` for any other `Iterable` (Q1142). */
public inline operator fun <T> SetLike<T>.minus(elements: Iterable<T>): Set<T> {
    val other = elements.toList()
    val result = mutableSetOf<T>()
    for (x in this) {
        if (!other.contains(x)) {
            result.add(x)
        }
    }
    return result
}

/** `set + array` (a `vararg`): a new set with the elements of both. */
public inline operator fun <T> SetLike<T>.plus(elements: Array<out T>): Set<T> {
    val result = mutableSetOf<T>()
    for (x in this) {
        result.add(x)
    }
    for (x in elements) {
        result.add(x)
    }
    return result
}

/** `set - array` (a `vararg`): a new set without the elements of [elements]. */
public inline operator fun <T> SetLike<T>.minus(elements: Array<out T>): Set<T> {
    val result = mutableSetOf<T>()
    for (x in this) {
        if (!elements.contains(x)) {
            result.add(x)
        }
    }
    return result
}

/** `list - array` (a `vararg`): a new list without the elements that are in [elements]. */
public inline operator fun <T> List<T>.minus(elements: Array<out T>): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(size)
    for (x in this) {
        if (!elements.contains(x)) {
            result.add(x)
        }
    }
    return result
}

/** `list - set`: a new list without the elements that are in [elements]. */
public inline operator fun <T> List<T>.minus(elements: Set<T>): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(size)
    for (x in this) {
        if (!elements.contains(x)) {
            result.add(x)
        }
    }
    return result
}

/** `list + set`: a new list with the elements of the set after the elements of the list (the order of a set is not defined, D14). */
public inline operator fun <T> List<T>.plus(elements: Set<T>): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(size + elements.size)
    for (x in this) {
        result.add(x)
    }
    for (x in elements) {
        result.add(x)
    }
    return result
}

/** `set - element`: a new set without the element. */
public inline operator fun <T> SetLike<T>.minus(element: T): Set<T> {
    val result = mutableSetOf<T>()
    for (x in this) {
        if (x != element) {
            result.add(x)
        }
    }
    return result
}

/** `set - elements`: a new set without the elements of [elements]. */
public inline operator fun <T> SetLike<T>.minus(elements: SetLike<T>): Set<T> {
    val result = mutableSetOf<T>()
    for (x in this) {
        if (!elements.contains(x)) {
            result.add(x)
        }
    }
    return result
}

/** `xs - element`: a new list without the first element equal to [element] (`indexOf`: `slices.Index`, or `rt.ListIndexOf` for a data class element, P-176). */
@AsksElements
public inline operator fun <T> List<T>.minus(element: T): List<T> {
    val index = indexOf(element)
    val result = mutableListOf<T>()
    result.ensureCapacity(size)
    for (i in 0 until size) {
        if (i != index) {
            result.add(this[i])
        }
    }
    return result
}

/** A new list with the elements from index [from] (inclusive) to [to] (exclusive): `slices.Clone` of a sub-slice, so no loop. */
@GoIntrinsic("slices.Clone(\$0[\$1:\$2])")
public fun <E> List<E>.copyRange(from: Int, to: Int): List<E>

/** Consecutive chunks of [size] elements; the last chunk may be shorter. A [size] below 1 throws `IllegalArgumentException`. */
public inline fun <T> List<T>.chunked(size: Int): List<List<T>> {
    checkChunkSize(size)
    val result = mutableListOf<List<T>>()
    var start = 0
    while (start < this.size) {
        val end = if (start + size < this.size) start + size else this.size
        result.add(copyRange(start, end))
        start = end
    }
    return result
}

/** Every window of [size] consecutive elements (step 1, no partial windows). A [size] below 1 throws `IllegalArgumentException`. */
public inline fun <T> List<T>.windowed(size: Int): List<List<T>> {
    checkWindowSize(size)
    val result = mutableListOf<List<T>>()
    for (start in 0 until this.size - size + 1) {
        result.add(copyRange(start, start + size))
    }
    return result
}

// ------------------------------------------------------------ nullable elements (S3-09)

/** P-120 (Q477): the elements of an array that are not `null`, in order (`Array<Int?>` is `[]*int`, the result `[]int`). */
public inline fun <T : Any> Array<out T?>.filterNotNull(): List<T> {
    val result = mutableListOf<T>()
    for (element in this) {
        if (element != null) {
            result.add(element!!)
        }
    }
    return result
}

// ------------------------------------------------------------ Pair results (S2-08)

/** The pairs of the elements at the same index; the result has the length of the shorter list. */
public inline infix fun <T, R> List<T>.zip(other: List<R>): List<Pair<T, R>> {
    val n = if (size < other.size) size else other.size
    val result = mutableListOf<Pair<T, R>>()
    result.ensureCapacity(n)
    for (i in 0 until n) {
        result.add(Pair(this[i], other[i]))
    }
    return result
}

public inline fun <T, R, V> List<T>.zip(other: List<R>, transform: (T, R) -> V): List<V> {
    val n = if (size < other.size) size else other.size
    val result = mutableListOf<V>()
    result.ensureCapacity(n)
    for (i in 0 until n) {
        result.add(transform(this[i], other[i]))
    }
    return result
}

/** The entries of a map as pairs; the order is that of Go's map (random). */
public inline fun <K, V> MapLike<K, V>.toList(): List<Pair<K, V>> {
    val result = mutableListOf<Pair<K, V>>()
    for ((key, value) in this) {
        result.add(Pair(key, value))
    }
    return result
}

// ------------------------------------------------------------ sets and entries (P-24, Q207)
// A `Set<T>` is a Go map, so these loops are `for x := range set` (random order, D14): the result lists are in that order, `sorted()` makes it stable.
// Results are always non-nil lists (ADR-0019).

/** The elements as a new list, in the order of the Go map (use `sorted()` for a stable one). */
public inline fun <T> Set<T>.toList(): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(size)
    for (element in this) {
        result.add(element)
    }
    return result
}

// ------------------------------------------------------------ with a sequence (P-873)
// Kotlin declares these for every `Iterable`; a list and a set have them too, or `xs + sequence` would be the ambiguous choice between `List + element` and `Iterable + sequence`.

/** `xs + sequence`: a new list with the elements of the sequence, which is walked now, after those of the list. */
public inline operator fun <T> List<T>.plus(elements: Sequence<T>): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(size)
    for (x in this) {
        result.add(x)
    }
    for (x in elements) {
        result.add(x)
    }
    return result
}

/** `xs - sequence`: a new list without the elements that are in [elements] (every occurrence); the sequence is walked once. */
public inline operator fun <T> List<T>.minus(elements: Sequence<T>): List<T> {
    val other = elements.toList()
    val result = mutableListOf<T>()
    result.ensureCapacity(size)
    for (x in this) {
        if (!other.contains(x)) {
            result.add(x)
        }
    }
    return result
}

public inline operator fun <T> SetLike<T>.plus(elements: Sequence<T>): Set<T> {
    val result = mutableSetOf<T>()
    for (x in this) {
        result.add(x)
    }
    for (x in elements) {
        result.add(x)
    }
    return result
}

public inline operator fun <T> SetLike<T>.minus(elements: Sequence<T>): Set<T> {
    val other = elements.toList()
    val result = mutableSetOf<T>()
    for (x in this) {
        if (!other.contains(x)) {
            result.add(x)
        }
    }
    return result
}

/** A set again, as in Kotlin (that of any other `Iterable` is a list). */
public inline fun <T> SetLike<T>.plusElement(element: T): Set<T> = plus(element)

public inline fun <T> SetLike<T>.minusElement(element: T): Set<T> = minus(element)
