@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.collections

import gokotlin.internal.GoIntrinsic
import gokotlin.internal.checkChunkSize
import gokotlin.internal.checkElementCount
import gokotlin.internal.checkWindowSize
import gokotlin.internal.getOrZero

// Collection transforms (S2-04). Each operator is an ordinary Kotlin `inline` function over `List<T>` (a Go slice, ADR-0004): the
// backend inlines it, every stage is a plain Go loop and no lambda or function call remains. Results are new lists (copy semantics,
// also for `take` / `drop`). The type parameters are plain: `InlinePhase` makes the inliner substitute them (S3-23).
// `zip`, `associate`, `partition` and `unzip` (S2-08) are at the end; `mapNotNull` / `filterNotNull` are at the end (S3-09); Set, array and Map.Entry
// receivers are not provided yet (see docs/dialect.md#transforms-s2-04).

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

/** Copy sorted the greatest first (stable); the receiver is not changed. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedDescendingOrdered(\$0)", unorderedTarget = "`github.com/CaspianVahagn/gokotlin/rt`.SortedDescending(\$0)")
public fun <T : Comparable<T>> List<T>.sortedDescending(): List<T>

/** NaN comes first, as in Kotlin. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedDescending(\$0)")
public fun List<Double>.sortedDescending(): List<Double>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedDescending(\$0)")
public fun List<Float>.sortedDescending(): List<Float>

/** The elements of a set in order, as a list (`m.keys.sorted()` is the keys of a map in order). Go's map order is random, this is the way to a stable one. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedKeys(\$0)", unorderedTarget = "`github.com/CaspianVahagn/gokotlin/rt`.SortedKeysFunc(\$0)")
public fun <T : Comparable<T>> Set<T>.sorted(): List<T>

public inline fun <T> List<T>.forEach(action: (T) -> Unit) {
    for (element in this) {
        action(element)
    }
}

public inline fun <T> List<T>.forEachIndexed(action: (index: Int, T) -> Unit) {
    for (index in 0 until size) {
        action(index, this[index])
    }
}

public inline fun <T, R> List<T>.map(transform: (T) -> R): List<R> {
    val result = mutableListOf<R>()
    result.ensureCapacity(size)
    for (element in this) {
        result.add(transform(element))
    }
    return result
}

public inline fun <T, R> List<T>.mapIndexed(transform: (index: Int, T) -> R): List<R> {
    val result = mutableListOf<R>()
    result.ensureCapacity(size)
    for (index in 0 until size) {
        result.add(transform(index, this[index]))
    }
    return result
}

public inline fun <T> List<T>.filter(predicate: (T) -> Boolean): List<T> {
    val result = mutableListOf<T>()
    for (element in this) {
        if (predicate(element)) {
            result.add(element)
        }
    }
    return result
}

public inline fun <T> List<T>.filterNot(predicate: (T) -> Boolean): List<T> {
    val result = mutableListOf<T>()
    for (element in this) {
        if (!predicate(element)) {
            result.add(element)
        }
    }
    return result
}

/** P-142: the elements that are instances of [R], in order (a type test of each element, `x.(T)` in Go). */
public inline fun <reified R> List<*>.filterIsInstance(): List<R> {
    val result = mutableListOf<R>()
    for (element in this) {
        if (element is R) {
            result.add(element)
        }
    }
    return result
}

/** P-142: runs [action] on each element and returns the list itself (Kotlin's `onEach` of a collection). */
public inline fun <T> List<T>.onEach(action: (T) -> Unit): List<T> {
    for (element in this) {
        action(element)
    }
    return this
}

/** `transform` returns a `List` (Kotlin: `Iterable`); the results are concatenated in order. */
public inline fun <T, R> List<T>.flatMap(transform: (T) -> List<R>): List<R> {
    val result = mutableListOf<R>()
    for (element in this) {
        for (inner in transform(element)) {
            result.add(inner)
        }
    }
    return result
}

public inline fun <E> List<List<E>>.flatten(): List<E> {
    val result = mutableListOf<E>()
    for (inner in this) {
        for (element in inner) {
            result.add(element)
        }
    }
    return result
}

/** Groups keep the order of their first and later elements; the keys of the map are in Go's random map order (D14). */
public inline fun <T, K> List<T>.groupBy(keySelector: (T) -> K): Map<K, List<T>> {
    val groups = mutableMapOf<K, List<T>>()
    for (element in this) {
        val key = keySelector(element)
        groups[key] = listWithAppended(groups.getOrZero(key), element)
    }
    return groups
}

/** The last element of each key wins, as in Kotlin. */
public inline fun <T, K> List<T>.associateBy(keySelector: (T) -> K): Map<K, T> {
    val result = mutableMapOf<K, T>()
    for (element in this) {
        result[keySelector(element)] = element
    }
    return result
}

/** The last element of each key wins, as in Kotlin. */
public inline fun <T, V> List<T>.associateWith(valueSelector: (T) -> V): Map<T, V> {
    val result = mutableMapOf<T, V>()
    for (element in this) {
        result[element] = valueSelector(element)
    }
    return result
}

public inline fun <T> List<T>.distinct(): List<T> {
    val seen = mutableSetOf<T>()
    val result = mutableListOf<T>()
    for (element in this) {
        if (!seen.contains(element)) {
            seen.add(element)
            result.add(element)
        }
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

/**
 * The elements of a set (`m.keys` too) ordered by [comparator] (P-258): a new list sorted stably. The set is a Go map, so elements the comparator calls equal come in the
 * random order of a Go map walk (D14); a comparator that tells every two elements apart gives a stable result.
 */
public inline fun <T> Set<T>.sortedWith(comparator: Comparator<in T>): List<T> {
    val result = toList()
    result.sortStableInPlaceWith(comparator)
    return result
}

/** As [List.sortedWith] for any other `Iterable` (`Map.values`, an `Iterable` value, a class that implements it; P-258): the elements in the order of the iteration, sorted stably. */
public inline fun <T> Iterable<T>.sortedWith(comparator: Comparator<in T>): List<T> {
    val result = toList()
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

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Set<T>.sortedBy(crossinline selector: (T) -> K?): List<T> = toList().sortedBy(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Iterable<T>.sortedBy(crossinline selector: (T) -> K?): List<T> = toList().sortedBy(selector)

/** As [sortedByDescending] for a key that may be null (P-502): null is the smallest key, as Kotlin's `compareValues` orders. */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> List<T>.sortedByDescending(crossinline selector: (T) -> K?): List<T> {
    val result = cloneForSort()
    result.sortStableInPlace { a, b -> compareValues(selector(b), selector(a)) }
    return result
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Set<T>.sortedByDescending(crossinline selector: (T) -> K?): List<T> = toList().sortedByDescending(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Iterable<T>.sortedByDescending(crossinline selector: (T) -> K?): List<T> = toList().sortedByDescending(selector)

// P-502: `Double` / `Float` keys have their own form on every receiver, without which Kotlin's overload resolution takes the non-null key over the nullable one.
@OverloadResolutionByLambdaReturnType
public inline fun <T> Set<T>.sortedBy(crossinline selector: (T) -> Double): List<T> = toList().sortedBy(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.sortedBy(crossinline selector: (T) -> Double): List<T> = toList().sortedBy(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T> Set<T>.sortedBy(crossinline selector: (T) -> Float): List<T> = toList().sortedBy(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.sortedBy(crossinline selector: (T) -> Float): List<T> = toList().sortedBy(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T> Set<T>.sortedByDescending(crossinline selector: (T) -> Double): List<T> = toList().sortedByDescending(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.sortedByDescending(crossinline selector: (T) -> Double): List<T> = toList().sortedByDescending(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T> Set<T>.sortedByDescending(crossinline selector: (T) -> Float): List<T> = toList().sortedByDescending(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.sortedByDescending(crossinline selector: (T) -> Float): List<T> = toList().sortedByDescending(selector)

/** As [List.sortedBy] for a `Set` (Q606): the elements in the order of the iteration, sorted stably. */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Set<T>.sortedBy(crossinline selector: (T) -> K): List<T> = toList().sortedBy(selector)

/** As [List.sortedByDescending] for a `Set` (Q606). */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Set<T>.sortedByDescending(crossinline selector: (T) -> K): List<T> = toList().sortedByDescending(selector)

/** As [List.sortedBy] for any other `Iterable` (`Map.values`, a class that implements it; Q606): the elements of the iteration, sorted stably. */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Iterable<T>.sortedBy(crossinline selector: (T) -> K): List<T> = toList().sortedBy(selector)

/** As [List.sortedByDescending] for any other `Iterable` (Q606). */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Iterable<T>.sortedByDescending(crossinline selector: (T) -> K): List<T> = toList().sortedByDescending(selector)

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
public inline operator fun <T> Set<T>.plus(element: T): Set<T> {
    val result = mutableSetOf<T>()
    for (x in this) {
        result.add(x)
    }
    result.add(element)
    return result
}

/** `set + elements`: a new set with the elements of both. (A `Set` is a Go map and is not an `Iterable` in Go, so there is one form per argument type.) */
public inline operator fun <T> Set<T>.plus(elements: Set<T>): Set<T> {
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
public inline operator fun <T> Set<T>.plus(elements: List<T>): Set<T> {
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
public inline operator fun <T> Set<T>.plus(elements: Iterable<T>): Set<T> {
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
public inline operator fun <T> Set<T>.minus(elements: List<T>): Set<T> {
    val result = mutableSetOf<T>()
    for (x in this) {
        if (!elements.contains(x)) {
            result.add(x)
        }
    }
    return result
}

/** `set - elements` for any other `Iterable` (Q1142). */
public inline operator fun <T> Set<T>.minus(elements: Iterable<T>): Set<T> {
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
public inline operator fun <T> Set<T>.plus(elements: Array<out T>): Set<T> {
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
public inline operator fun <T> Set<T>.minus(elements: Array<out T>): Set<T> {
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
public inline operator fun <T> Set<T>.minus(element: T): Set<T> {
    val result = mutableSetOf<T>()
    for (x in this) {
        if (x != element) {
            result.add(x)
        }
    }
    return result
}

/** `set - elements`: a new set without the elements of [elements]. */
public inline operator fun <T> Set<T>.minus(elements: Set<T>): Set<T> {
    val result = mutableSetOf<T>()
    for (x in this) {
        if (!elements.contains(x)) {
            result.add(x)
        }
    }
    return result
}

/** `xs - element`: a new list without the first element equal to [element] (`indexOf`: `slices.Index`, or `rt.ListIndexOf` for a data class element, P-176). */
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

/**
 * The elements that are not `null`, in order; a `List<Int?>` is `[]*int` and the result `[]int`. The `!!` is the unboxing: the smart cast of a
 * type parameter has no cast node in the IR to carry it (the check cannot fail).
 */
public inline fun <T : Any> List<T?>.filterNotNull(): List<T> {
    val result = mutableListOf<T>()
    for (element in this) {
        if (element != null) {
            result.add(element!!)
        }
    }
    return result
}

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

/** The results of [transform] that are not `null`, in order. */
public inline fun <T, R : Any> List<T>.mapNotNull(transform: (T) -> R?): List<R> {
    val result = mutableListOf<R>()
    for (element in this) {
        val value = transform(element)
        if (value != null) {
            result.add(value!!)
        }
    }
    return result
}

// ------------------------------------------------------------ Pair results (S2-08)

/** The pairs of the elements at the same index; the result has the length of the shorter list. */
public inline fun <T, R> List<T>.zip(other: List<R>): List<Pair<T, R>> {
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

/** The last pair of each key wins, as in Kotlin. */
public inline fun <T, K, V> List<T>.associate(transform: (T) -> Pair<K, V>): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for (element in this) {
        val pair = transform(element)
        result[pair.first] = pair.second
    }
    return result
}

/** The elements for which [predicate] holds, and the others, each in order. */
public inline fun <T> List<T>.partition(predicate: (T) -> Boolean): Pair<List<T>, List<T>> {
    val matching = mutableListOf<T>()
    val rest = mutableListOf<T>()
    for (element in this) {
        if (predicate(element)) {
            matching.add(element)
        } else {
            rest.add(element)
        }
    }
    return Pair<List<T>, List<T>>(matching, rest)
}

public inline fun <A, B> List<Pair<A, B>>.unzip(): Pair<List<A>, List<B>> {
    val firsts = mutableListOf<A>()
    val seconds = mutableListOf<B>()
    for (pair in this) {
        firsts.add(pair.first)
        seconds.add(pair.second)
    }
    return Pair<List<A>, List<B>>(firsts, seconds)
}

/** The entries of a map as pairs; the order is that of Go's map (random). */
public inline fun <K, V> Map<K, V>.toList(): List<Pair<K, V>> {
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

/** The distinct elements as a new set. */
public inline fun <T> List<T>.toSet(): Set<T> {
    val result = mutableSetOf<T>()
    for (element in this) {
        result.add(element)
    }
    return result
}

/** A new set with the same elements. */
public inline fun <T> Set<T>.toSet(): Set<T> {
    val result = mutableSetOf<T>()
    for (element in this) {
        result.add(element)
    }
    return result
}

public inline fun <T> Set<T>.filter(predicate: (T) -> Boolean): List<T> {
    val result = mutableListOf<T>()
    for (element in this) {
        if (predicate(element)) {
            result.add(element)
        }
    }
    return result
}

public inline fun <T, R> Set<T>.map(transform: (T) -> R): List<R> {
    val result = mutableListOf<R>()
    result.ensureCapacity(size)
    for (element in this) {
        result.add(transform(element))
    }
    return result
}

public inline fun <T> Set<T>.forEach(action: (T) -> Unit) {
    for (element in this) {
        action(element)
    }
}

public inline fun <T> Set<T>.any(predicate: (T) -> Boolean): Boolean {
    for (element in this) {
        if (predicate(element)) {
            return true
        }
    }
    return false
}

public inline fun <T> Set<T>.all(predicate: (T) -> Boolean): Boolean {
    for (element in this) {
        if (!predicate(element)) {
            return false
        }
    }
    return true
}

public inline fun <T> Set<T>.none(predicate: (T) -> Boolean): Boolean {
    for (element in this) {
        if (predicate(element)) {
            return false
        }
    }
    return true
}

public inline fun <T> Set<T>.count(predicate: (T) -> Boolean): Int {
    var n = 0
    for (element in this) {
        if (predicate(element)) {
            n++
        }
    }
    return n
}

public inline fun <T> Set<T>.count(): Int = size
