@file:Suppress("UNINITIALIZED_VARIABLE")

package kotlin.collections

import gokotlin.internal.AsksArgument
import gokotlin.internal.checkChunkSize
import gokotlin.internal.checkElementCount
import gokotlin.internal.checkWindowSize
import gokotlin.internal.getOrZero
import gokotlin.internal.indexedValue
import kotlin.ranges.sizeHint
import kotlin.sequences.Sequence
import kotlin.sequences.toList

// The collection functions (P-497, ADR-0064): one body per function, an inline `for` over an `Iterable<T>`, for every collection: a `List`, a `Set`, `m.keys`, `m.values`,
// `m.entries`, a range or progression written at the call or kept in a local `val`, a class of the program that implements `Iterable`, and an `Iterable` value (`rt.Iterable[T]`).
// The compiler lowers the loop by the static type of the argument (IterableSources, ForLoopsLowering): `for _, x := range xs`, `for x := range set`, `for key, value := range m`,
// `for i := 1; i <= 5; i++`; only an `Iterable` value or a class is walked through `Iterator()`. So a body here
//   - walks `this` with `for` and reads neither an index nor the size; `sizeHint(this)` is the room to reserve, where the size is known,
//   - leaves a loop with `break` and returns after it: a `return` from inside would need a wrapper loop in Go,
//   - gives a new, non-nil list, set or map (ADR-0019), and fails with the message of Kotlin's `Iterable` overload.
// A `List` has an overload of its own in Aggregates.kt / Transforms.kt / Everyday.kt only where an index, `len` or a call of Go makes better Go; Kotlin picks it for a list
// (the more specific receiver). A `var` without a value (`var best: T`) is Go's `var best T`; it is read only after a first element was found.

public inline fun <T, R> Iterable<T>.fold(initial: R, operation: (acc: R, T) -> R): R {
    var accumulator = initial
    for (element in this) {
        accumulator = operation(accumulator, element)
    }
    return accumulator
}

/** Fails when there is no element (Kotlin: `UnsupportedOperationException`). */
public inline fun <S, T : S> Iterable<T>.reduce(operation: (acc: S, T) -> S): S {
    var found = false
    var accumulator: S
    for (element in this) {
        if (found) {
            accumulator = operation(accumulator, element)
        } else {
            accumulator = element
            found = true
        }
    }
    if (!found) {
        panicUnsupportedOperation("Empty collection can't be reduced.")
    }
    return accumulator
}

public inline fun <S, T : S> Iterable<T>.reduceOrNull(operation: (acc: S, T) -> S): S? {
    var found = false
    var accumulator: S
    for (element in this) {
        if (found) {
            accumulator = operation(accumulator, element)
        } else {
            accumulator = element
            found = true
        }
    }
    return if (found) accumulator else null
}

// `any()`, `none()` and `count()` of a `Collection` are its size.

public inline fun <T> Collection<T>.any(): Boolean = size > 0

/** True when there is an element; none is asked for. */
public inline fun <T> Iterable<T>.any(): Boolean = iterator().hasNext()

public inline fun <T> Iterable<T>.any(predicate: (T) -> Boolean): Boolean {
    var found = false
    for (element in this) {
        if (predicate(element)) {
            found = true
            break
        }
    }
    return found
}

public inline fun <T> Collection<T>.none(): Boolean = size == 0

public inline fun <T> Iterable<T>.none(): Boolean = !any()

public inline fun <T> Iterable<T>.none(predicate: (T) -> Boolean): Boolean {
    var found = false
    for (element in this) {
        if (predicate(element)) {
            found = true
            break
        }
    }
    return !found
}

public inline fun <T> Iterable<T>.all(predicate: (T) -> Boolean): Boolean {
    var holds = true
    for (element in this) {
        if (!predicate(element)) {
            holds = false
            break
        }
    }
    return holds
}

public inline fun <T> Collection<T>.count(): Int = size

public inline fun <T> Iterable<T>.count(): Int {
    var total = 0
    for (element in this) {
        total++
    }
    return total
}

public inline fun <T> Iterable<T>.count(predicate: (T) -> Boolean): Int {
    var total = 0
    for (element in this) {
        if (predicate(element)) {
            total++
        }
    }
    return total
}

// ------------------------------------------------------------ one element

/** Fails when there is no element (Kotlin: `NoSuchElementException`). */
public inline fun <T> Iterable<T>.first(): T {
    for (element in this) {
        return element
    }
    panicEmptyCollection("Collection is empty.")
}

/** The first element of a set, of a view of a map or of a value of the type `Collection` (P-543): tested for being empty first, so the loop has one way out. */
public inline fun <T> Collection<T>.first(): T {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var first: T
    for (element in this) {
        first = element
        break
    }
    return first
}

/** The first element for which [predicate] holds; the scan stops there. Fails when there is none. */
public inline fun <T> Iterable<T>.first(predicate: (T) -> Boolean): T {
    for (element in this) {
        if (predicate(element)) {
            return element
        }
    }
    panicEmptyCollection("Collection contains no element matching the predicate.")
}

public inline fun <T> Iterable<T>.firstOrNull(): T? {
    var first: T? = null
    for (element in this) {
        first = element
        break
    }
    return first
}

/** The first element for which [predicate] holds, or `null`; the scan stops there. */
public inline fun <T> Iterable<T>.firstOrNull(predicate: (T) -> Boolean): T? {
    for (element in this) {
        if (predicate(element)) {
            return element
        }
    }
    return null
}

public inline fun <T> Iterable<T>.find(predicate: (T) -> Boolean): T? {
    for (element in this) {
        if (predicate(element)) {
            return element
        }
    }
    return null
}

/** The last element, after a walk over all of them; fails when there is none. */
public inline fun <T> Iterable<T>.last(): T {
    var found = false
    var last: T
    for (element in this) {
        last = element
        found = true
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return last
}

public inline fun <T> Iterable<T>.lastOrNull(): T? {
    var last: T? = null
    for (element in this) {
        last = element
    }
    return last
}

/** The last element for which [predicate] holds, after a walk over all of them; fails when there is none. */
public inline fun <T> Iterable<T>.last(predicate: (T) -> Boolean): T {
    var found = false
    var last: T
    for (element in this) {
        if (predicate(element)) {
            last = element
            found = true
        }
    }
    if (!found) {
        panicEmptyCollection("Collection contains no element matching the predicate.")
    }
    return last
}

public inline fun <T> Iterable<T>.lastOrNull(predicate: (T) -> Boolean): T? {
    var last: T? = null
    for (element in this) {
        if (predicate(element)) {
            last = element
        }
    }
    return last
}

/** The one element; none throws `NoSuchElementException`, more than one `IllegalArgumentException`. */
public inline fun <T> Collection<T>.single(): T {
    if (size > 1) {
        throw IllegalArgumentException("Collection has more than one element.")
    }
    return first()
}

public inline fun <T> Iterable<T>.single(): T {
    val elements = iterator()
    if (!elements.hasNext()) {
        panicEmptyCollection("Collection is empty.")
    }
    val single = elements.next()
    if (elements.hasNext()) {
        throw IllegalArgumentException("Collection has more than one element.")
    }
    return single
}

/** The one element for which [predicate] holds, as [single]. */
public inline fun <T> Iterable<T>.single(predicate: (T) -> Boolean): T {
    var found = false
    var single: T
    for (element in this) {
        if (predicate(element)) {
            if (found) {
                throw IllegalArgumentException("Collection contains more than one matching element.")
            }
            single = element
            found = true
        }
    }
    if (!found) {
        panicEmptyCollection("Collection contains no element matching the predicate.")
    }
    return single
}

/** The element at [index] in the order of the walk, which stops there; `IndexOutOfBoundsException` when there is none. */
public inline fun <T> Iterable<T>.elementAt(index: Int): T {
    var count = 0
    if (index >= 0) {
        for (element in this) {
            if (count == index) {
                return element
            }
            count++
        }
    }
    throw IndexOutOfBoundsException("Collection doesn't contain element at index $index.")
}

public inline fun <T> List<T>.elementAt(index: Int): T = this[index]

/** `x in xs` of an `Iterable` that is no `Collection` (a progression, a class that implements it): the walk stops at the first equal element. */
@AsksArgument
public inline operator fun <T> Iterable<T>.contains(element: T): Boolean {
    var found = false
    for (x in this) {
        if (x == element) {
            found = true
            break
        }
    }
    return found
}

/** The index of the first element equal to [element] in the order of the walk, or -1. */
@AsksArgument
public inline fun <T> Iterable<T>.indexOf(element: T): Int = indexOfFirst { it == element }

@AsksArgument
public inline fun <T> Iterable<T>.lastIndexOf(element: T): Int {
    var last = -1
    for ((index, x) in withIndex()) {
        if (x == element) {
            last = index
        }
    }
    return last
}

/** The index of the first element for which [predicate] holds, or -1. */
public inline fun <T> Iterable<T>.indexOfFirst(predicate: (T) -> Boolean): Int {
    var found = -1
    for ((index, element) in withIndex()) {
        if (predicate(element)) {
            found = index
            break
        }
    }
    return found
}

// ------------------------------------------------------------ numbers

// `sum`, `average` and `sumOf` by element type: the sum of `Int` is an `Int` (wraps as Int arithmetic does), `Long` a `Long`, `Double` a `Double`.

public inline fun Iterable<Int>.sum(): Int {
    var total = 0
    for (element in this) {
        total += element
    }
    return total
}

public inline fun Iterable<Long>.sum(): Long {
    var total = 0L
    for (element in this) {
        total += element
    }
    return total
}

public inline fun Iterable<Double>.sum(): Double {
    var total = 0.0
    for (element in this) {
        total += element
    }
    return total
}

/** The mean as a `Double`; the mean of no element is NaN (`0.0 / 0.0` in Go and in Kotlin). */
public inline fun Iterable<Int>.average(): Double {
    var total = 0.0
    var count = 0
    for (element in this) {
        total += element.toDouble()
        count++
    }
    return total / count.toDouble()
}

public inline fun Iterable<Long>.average(): Double {
    var total = 0.0
    var count = 0
    for (element in this) {
        total += element.toDouble()
        count++
    }
    return total / count.toDouble()
}

public inline fun Iterable<Double>.average(): Double {
    var total = 0.0
    var count = 0
    for (element in this) {
        total += element
        count++
    }
    return total / count.toDouble()
}

public inline fun <T> Iterable<T>.sumOf(selector: (T) -> Int): Int {
    var total = 0
    for (element in this) {
        total += selector(element)
    }
    return total
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.sumOf(selector: (T) -> Long): Long {
    var total = 0L
    for (element in this) {
        total += selector(element)
    }
    return total
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.sumOf(selector: (T) -> Double): Double {
    var total = 0.0
    for (element in this) {
        total += selector(element)
    }
    return total
}

// `min`, `max` and their kin: the first of equal elements is the result. The `Double` and `Float` forms fold with Go's `min` / `max` as Kotlin's do (NaN when any element is NaN, -0.0
// is less than 0.0); a `Double` or `Float` key compares with `compareTo` (NaN is the largest key), P-402.

public inline fun <T : Comparable<T>> Iterable<T>.min(): T {
    var found = false
    var best: T
    for (element in this) {
        if (!found || element < best) {
            best = element
            found = true
        }
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return best
}

public inline fun <T : Comparable<T>> Iterable<T>.minOrNull(): T? {
    var found = false
    var best: T
    for (element in this) {
        if (!found || element < best) {
            best = element
            found = true
        }
    }
    return if (found) best else null
}

public inline fun Iterable<Double>.min(): Double {
    var found = false
    var best: Double
    for (element in this) {
        best = if (found) minOf(best, element) else element
        found = true
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return best
}

public inline fun Iterable<Double>.minOrNull(): Double? {
    var found = false
    var best: Double
    for (element in this) {
        best = if (found) minOf(best, element) else element
        found = true
    }
    return if (found) best else null
}

public inline fun Iterable<Float>.min(): Float {
    var found = false
    var best: Float
    for (element in this) {
        best = if (found) minOf(best, element) else element
        found = true
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return best
}

public inline fun Iterable<Float>.minOrNull(): Float? {
    var found = false
    var best: Float
    for (element in this) {
        best = if (found) minOf(best, element) else element
        found = true
    }
    return if (found) best else null
}

public inline fun <T : Comparable<T>> Iterable<T>.max(): T {
    var found = false
    var best: T
    for (element in this) {
        if (!found || element > best) {
            best = element
            found = true
        }
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return best
}

public inline fun <T : Comparable<T>> Iterable<T>.maxOrNull(): T? {
    var found = false
    var best: T
    for (element in this) {
        if (!found || element > best) {
            best = element
            found = true
        }
    }
    return if (found) best else null
}

public inline fun Iterable<Double>.max(): Double {
    var found = false
    var best: Double
    for (element in this) {
        best = if (found) maxOf(best, element) else element
        found = true
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return best
}

public inline fun Iterable<Double>.maxOrNull(): Double? {
    var found = false
    var best: Double
    for (element in this) {
        best = if (found) maxOf(best, element) else element
        found = true
    }
    return if (found) best else null
}

public inline fun Iterable<Float>.max(): Float {
    var found = false
    var best: Float
    for (element in this) {
        best = if (found) maxOf(best, element) else element
        found = true
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return best
}

public inline fun Iterable<Float>.maxOrNull(): Float? {
    var found = false
    var best: Float
    for (element in this) {
        best = if (found) maxOf(best, element) else element
        found = true
    }
    return if (found) best else null
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Iterable<T>.minBy(selector: (T) -> K): T {
    var found = false
    var best: T
    var bestKey: K
    for (element in this) {
        val key = selector(element)
        if (!found || key < bestKey) {
            best = element
            bestKey = key
            found = true
        }
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return best
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Iterable<T>.minByOrNull(selector: (T) -> K): T? {
    var found = false
    var best: T
    var bestKey: K
    for (element in this) {
        val key = selector(element)
        if (!found || key < bestKey) {
            best = element
            bestKey = key
            found = true
        }
    }
    return if (found) best else null
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Iterable<T>.maxBy(selector: (T) -> K): T {
    var found = false
    var best: T
    var bestKey: K
    for (element in this) {
        val key = selector(element)
        if (!found || key > bestKey) {
            best = element
            bestKey = key
            found = true
        }
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return best
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Iterable<T>.maxByOrNull(selector: (T) -> K): T? {
    var found = false
    var best: T
    var bestKey: K
    for (element in this) {
        val key = selector(element)
        if (!found || key > bestKey) {
            best = element
            bestKey = key
            found = true
        }
    }
    return if (found) best else null
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, R : Comparable<R>> Iterable<T>.minOf(selector: (T) -> R): R {
    var found = false
    var best: R
    for (element in this) {
        val value = selector(element)
        if (!found || value < best) {
            best = value
            found = true
        }
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return best
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.minOf(selector: (T) -> Double): Double {
    var found = false
    var best: Double
    for (element in this) {
        val value = selector(element)
        best = if (found) minOf(best, value) else value
        found = true
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return best
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.minOf(selector: (T) -> Float): Float {
    var found = false
    var best: Float
    for (element in this) {
        val value = selector(element)
        best = if (found) minOf(best, value) else value
        found = true
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return best
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, R : Comparable<R>> Iterable<T>.maxOf(selector: (T) -> R): R {
    var found = false
    var best: R
    for (element in this) {
        val value = selector(element)
        if (!found || value > best) {
            best = value
            found = true
        }
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return best
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, R : Comparable<R>> Iterable<T>.maxOfOrNull(selector: (T) -> R): R? {
    var found = false
    var best: R
    for (element in this) {
        val value = selector(element)
        if (!found || value > best) {
            best = value
            found = true
        }
    }
    return if (found) best else null
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.maxOf(selector: (T) -> Double): Double {
    var found = false
    var best: Double
    for (element in this) {
        val value = selector(element)
        best = if (found) maxOf(best, value) else value
        found = true
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return best
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.maxOf(selector: (T) -> Float): Float {
    var found = false
    var best: Float
    for (element in this) {
        val value = selector(element)
        best = if (found) maxOf(best, value) else value
        found = true
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return best
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.maxOfOrNull(selector: (T) -> Double): Double? {
    var found = false
    var best: Double
    for (element in this) {
        val value = selector(element)
        best = if (found) maxOf(best, value) else value
        found = true
    }
    return if (found) best else null
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.maxOfOrNull(selector: (T) -> Float): Float? {
    var found = false
    var best: Float
    for (element in this) {
        val value = selector(element)
        best = if (found) maxOf(best, value) else value
        found = true
    }
    return if (found) best else null
}

// By a [Comparator] (P-502): the first of equal ones is kept, as in Kotlin.

public inline fun <T> Iterable<T>.maxWith(comparator: Comparator<in T>): T {
    var found = false
    var best: T
    for (element in this) {
        if (!found || comparator.compare(best, element) < 0) {
            best = element
            found = true
        }
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return best
}

public inline fun <T> Iterable<T>.maxWithOrNull(comparator: Comparator<in T>): T? {
    var found = false
    var best: T
    for (element in this) {
        if (!found || comparator.compare(best, element) < 0) {
            best = element
            found = true
        }
    }
    return if (found) best else null
}

public inline fun <T> Iterable<T>.minWith(comparator: Comparator<in T>): T {
    var found = false
    var best: T
    for (element in this) {
        if (!found || comparator.compare(best, element) > 0) {
            best = element
            found = true
        }
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return best
}

public inline fun <T> Iterable<T>.minWithOrNull(comparator: Comparator<in T>): T? {
    var found = false
    var best: T
    for (element in this) {
        if (!found || comparator.compare(best, element) > 0) {
            best = element
            found = true
        }
    }
    return if (found) best else null
}

public inline fun <T, R> Iterable<T>.maxOfWith(comparator: Comparator<in R>, selector: (T) -> R): R {
    var found = false
    var best: R
    for (element in this) {
        val value = selector(element)
        if (!found || comparator.compare(best, value) < 0) {
            best = value
            found = true
        }
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return best
}

public inline fun <T, R> Iterable<T>.maxOfWithOrNull(comparator: Comparator<in R>, selector: (T) -> R): R? {
    var found = false
    var best: R
    for (element in this) {
        val value = selector(element)
        if (!found || comparator.compare(best, value) < 0) {
            best = value
            found = true
        }
    }
    return if (found) best else null
}

public inline fun <T, R> Iterable<T>.minOfWith(comparator: Comparator<in R>, selector: (T) -> R): R {
    var found = false
    var best: R
    for (element in this) {
        val value = selector(element)
        if (!found || comparator.compare(best, value) > 0) {
            best = value
            found = true
        }
    }
    if (!found) {
        panicEmptyCollection("Collection is empty.")
    }
    return best
}

public inline fun <T, R> Iterable<T>.minOfWithOrNull(comparator: Comparator<in R>, selector: (T) -> R): R? {
    var found = false
    var best: R
    for (element in this) {
        val value = selector(element)
        if (!found || comparator.compare(best, value) > 0) {
            best = value
            found = true
        }
    }
    return if (found) best else null
}

// ------------------------------------------------------------ walks and transforms

public inline fun <T> Iterable<T>.forEach(action: (T) -> Unit) {
    for (element in this) {
        action(element)
    }
}

public inline fun <T> Iterable<T>.forEachIndexed(action: (index: Int, T) -> Unit) {
    for ((index, element) in withIndex()) {
        action(index, element)
    }
}

/** P-142: runs [action] on each element and returns the collection itself. */
public inline fun <T, C : Iterable<T>> C.onEach(action: (T) -> Unit): C {
    for (element in this) {
        action(element)
    }
    return this
}

public inline fun <T, R> Iterable<T>.map(transform: (T) -> R): List<R> {
    val result = mutableListOf<R>()
    result.ensureCapacity(sizeHint(this))
    for (element in this) {
        result.add(transform(element))
    }
    return result
}

public inline fun <T, R> Iterable<T>.mapIndexed(transform: (index: Int, T) -> R): List<R> {
    val result = mutableListOf<R>()
    result.ensureCapacity(sizeHint(this))
    for ((index, element) in withIndex()) {
        result.add(transform(index, element))
    }
    return result
}

/** The results of [transform] that are not `null`, in order. */
public inline fun <T, R : Any> Iterable<T>.mapNotNull(transform: (T) -> R?): List<R> {
    val result = mutableListOf<R>()
    for (element in this) {
        val value = transform(element)
        if (value != null) {
            result.add(value!!)
        }
    }
    return result
}

public inline fun <T> Iterable<T>.filter(predicate: (T) -> Boolean): List<T> {
    val result = mutableListOf<T>()
    for (element in this) {
        if (predicate(element)) {
            result.add(element)
        }
    }
    return result
}

public inline fun <T> Iterable<T>.filterNot(predicate: (T) -> Boolean): List<T> {
    val result = mutableListOf<T>()
    for (element in this) {
        if (!predicate(element)) {
            result.add(element)
        }
    }
    return result
}

public inline fun <T> Iterable<T>.filterIndexed(predicate: (index: Int, T) -> Boolean): List<T> {
    val result = mutableListOf<T>()
    for ((index, element) in withIndex()) {
        if (predicate(index, element)) {
            result.add(element)
        }
    }
    return result
}

/** P-142: the elements that are instances of [R], in order (a type test of each element, `x.(T)` in Go). */
public inline fun <reified R> Iterable<*>.filterIsInstance(): List<R> {
    val result = mutableListOf<R>()
    for (element in this) {
        if (element is R) {
            result.add(element)
        }
    }
    return result
}

/**
 * The elements that are not `null`, in order; a `List<Int?>` is `[]*int` and the result `[]int`. The `!!` is the unboxing: the smart cast of a
 * type parameter has no cast node in the IR to carry it (the check cannot fail).
 */
public inline fun <T : Any> Iterable<T?>.filterNotNull(): List<T> {
    val result = mutableListOf<T>()
    for (element in this) {
        if (element != null) {
            result.add(element!!)
        }
    }
    return result
}

/** `transform` returns a `List` (Kotlin: `Iterable`); the results are concatenated in order. */
public inline fun <T, R> Iterable<T>.flatMap(transform: (T) -> List<R>): List<R> {
    val result = mutableListOf<R>()
    for (element in this) {
        for (inner in transform(element)) {
            result.add(inner)
        }
    }
    return result
}

public inline fun <E> Iterable<Iterable<E>>.flatten(): List<E> {
    val result = mutableListOf<E>()
    for (inner in this) {
        for (element in inner) {
            result.add(element)
        }
    }
    return result
}

/** Groups keep the order of their first and later elements; the keys of the map are in Go's random map order (D14). */
public inline fun <T, K> Iterable<T>.groupBy(keySelector: (T) -> K): Map<K, List<T>> {
    val groups = mutableMapOf<K, List<T>>()
    for (element in this) {
        val key = keySelector(element)
        groups[key] = listWithAppended(groups.getOrZero(key), element)
    }
    return groups
}

/** The last pair of each key wins, as in Kotlin. */
public inline fun <T, K, V> Iterable<T>.associate(transform: (T) -> Pair<K, V>): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for (element in this) {
        val pair = transform(element)
        result[pair.first] = pair.second
    }
    return result
}

/** The last element of each key wins, as in Kotlin. */
public inline fun <T, K> Iterable<T>.associateBy(keySelector: (T) -> K): Map<K, T> {
    val result = mutableMapOf<K, T>()
    for (element in this) {
        result[keySelector(element)] = element
    }
    return result
}

/** The last element of each key wins, as in Kotlin. */
public inline fun <T, V> Iterable<T>.associateWith(valueSelector: (T) -> V): Map<T, V> {
    val result = mutableMapOf<T, V>()
    for (element in this) {
        result[element] = valueSelector(element)
    }
    return result
}

public inline fun <T> Iterable<T>.distinct(): List<T> {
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

/** The elements for which [predicate] holds, and the others, each in order. */
public inline fun <T> Iterable<T>.partition(predicate: (T) -> Boolean): Pair<List<T>, List<T>> {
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

public inline fun <A, B> Iterable<Pair<A, B>>.unzip(): Pair<List<A>, List<B>> {
    val firsts = mutableListOf<A>()
    val seconds = mutableListOf<B>()
    for (pair in this) {
        firsts.add(pair.first)
        seconds.add(pair.second)
    }
    return Pair<List<A>, List<B>>(firsts, seconds)
}

/** The pairs of the elements at the same place of the two walks; the result has the length of the shorter one, and no element is asked for beyond it. */
public inline infix fun <T, R> Iterable<T>.zip(other: Iterable<R>): List<Pair<T, R>> = zip(other) { a, b -> Pair(a, b) }

public inline fun <T, R, V> Iterable<T>.zip(other: Iterable<R>, transform: (T, R) -> V): List<V> {
    val result = mutableListOf<V>()
    val others = other.iterator()
    if (others.hasNext()) {
        for (element in this) {
            result.add(transform(element, others.next()))
            if (!others.hasNext()) {
                break
            }
        }
    }
    return result
}

/** P-815: beside a list, which is read by index: `xs.withIndex().zip(ys)` needs no iterator. */
public inline infix fun <T, R> Iterable<T>.zip(other: List<R>): List<Pair<T, R>> = zip(other) { a, b -> Pair(a, b) }

public inline fun <T, R, V> Iterable<T>.zip(other: List<R>, transform: (T, R) -> V): List<V> {
    val n = other.size
    val result = mutableListOf<V>()
    result.ensureCapacity(minOf(sizeHint(this), n))
    if (n > 0) {
        var i = 0
        for (element in this) {
            result.add(transform(element, other[i]))
            i++
            if (i >= n) {
                break
            }
        }
    }
    return result
}

// ------------------------------------------------------------ parts

/** The first [n] elements; the walk stops after them. A negative [n] throws `IllegalArgumentException` (P-484). */
public inline fun <T> Iterable<T>.take(n: Int): List<T> {
    checkElementCount(n)
    val result = mutableListOf<T>()
    if (n > 0) {
        for (element in this) {
            result.add(element)
            if (result.size == n) {
                break
            }
        }
    }
    return result
}

public inline fun <T> Iterable<T>.takeWhile(predicate: (T) -> Boolean): List<T> {
    val result = mutableListOf<T>()
    for (element in this) {
        if (!predicate(element)) {
            break
        }
        result.add(element)
    }
    return result
}

public inline fun <T> Iterable<T>.drop(n: Int): List<T> {
    checkElementCount(n)
    val result = mutableListOf<T>()
    var left = n
    for (element in this) {
        if (left > 0) {
            left--
        } else {
            result.add(element)
        }
    }
    return result
}

/** Consecutive chunks of [size] elements; the last chunk may be shorter. A [size] below 1 throws `IllegalArgumentException`. */
public inline fun <T> Iterable<T>.chunked(size: Int): List<List<T>> {
    checkChunkSize(size)
    val result = mutableListOf<List<T>>()
    var chunk = emptyList<T>()
    for (element in this) {
        chunk = listWithAppended(chunk, element)
        if (chunk.size == size) {
            result.add(chunk)
            chunk = emptyList<T>()
        }
    }
    if (chunk.size > 0) {
        result.add(chunk)
    }
    return result
}

/** Every window of [size] consecutive elements (step 1, no partial windows). A [size] below 1 throws `IllegalArgumentException`. */
public inline fun <T> Iterable<T>.windowed(size: Int): List<List<T>> {
    checkWindowSize(size)
    val elements = toList()
    val result = mutableListOf<List<T>>()
    for (start in 0 until elements.size - size + 1) {
        result.add(elements.copyRange(start, start + size))
    }
    return result
}

// ------------------------------------------------------------ copies

/** The elements as a new list, in the order of the walk; the order of a `Set` or a `Map` is that of a Go map (random, D14; `sorted()` gives a stable one). */
public inline fun <T> Iterable<T>.toList(): List<T> = toMutableList()

public inline fun <T> Iterable<T>.toMutableList(): MutableList<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(sizeHint(this))
    for (element in this) {
        result.add(element)
    }
    return result
}

/** The distinct elements as a new set. */
public inline fun <T> Iterable<T>.toSet(): Set<T> = toMutableSet()

public inline fun <T> Iterable<T>.toMutableSet(): MutableSet<T> {
    val result = mutableSetOf<T>()
    for (element in this) {
        result.add(element)
    }
    return result
}

public inline fun <T> Iterable<T>.reversed(): List<T> = toList().reversed()

/** Sorted copy in the order of `compareTo`; the collection is not changed. */
public inline fun <T : Comparable<T>> Iterable<T>.sorted(): List<T> {
    val result = toMutableList()
    result.sort()
    return result
}

/** NaN last, as Kotlin. */
public inline fun Iterable<Double>.sorted(): List<Double> {
    val result = toMutableList()
    result.sort()
    return result
}

public inline fun Iterable<Float>.sorted(): List<Float> {
    val result = toMutableList()
    result.sort()
    return result
}

public inline fun Iterable<Nothing>.sorted(): List<Nothing> = toList()

public inline fun <T : Comparable<T>> Iterable<T>.sortedDescending(): List<T> = toList().sortedDescending()

public inline fun Iterable<Double>.sortedDescending(): List<Double> = toList().sortedDescending()

public inline fun Iterable<Float>.sortedDescending(): List<Float> = toList().sortedDescending()

public inline fun Iterable<Nothing>.sortedDescending(): List<Nothing> = toList()

/** The elements in the order of [comparator], sorted stably from the order of the walk (P-258): equal elements of a set come in the random order of a Go map (D14). */
public inline fun <T> Iterable<T>.sortedWith(comparator: Comparator<in T>): List<T> {
    val result = toList()
    result.sortStableInPlaceWith(comparator)
    return result
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Iterable<T>.sortedBy(crossinline selector: (T) -> K): List<T> {
    val result = toList()
    result.sortStableInPlace { a, b ->
        val x = selector(a)
        val y = selector(b)
        if (x < y) -1 else if (x > y) 1 else 0
    }
    return result
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Iterable<T>.sortedBy(crossinline selector: (T) -> K?): List<T> {
    val result = toList()
    result.sortStableInPlace { a, b -> compareValues(selector(a), selector(b)) }
    return result
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.sortedBy(crossinline selector: (T) -> Double): List<T> {
    val result = toList()
    result.sortStableInPlace { a, b -> selector(a).compareTo(selector(b)) }
    return result
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.sortedBy(crossinline selector: (T) -> Float): List<T> {
    val result = toList()
    result.sortStableInPlace { a, b -> selector(a).compareTo(selector(b)) }
    return result
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Iterable<T>.sortedByDescending(crossinline selector: (T) -> K): List<T> {
    val result = toList()
    result.sortStableInPlace { a, b ->
        val x = selector(a)
        val y = selector(b)
        if (x > y) -1 else if (x < y) 1 else 0
    }
    return result
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Iterable<T>.sortedByDescending(crossinline selector: (T) -> K?): List<T> {
    val result = toList()
    result.sortStableInPlace { a, b -> compareValues(selector(b), selector(a)) }
    return result
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.sortedByDescending(crossinline selector: (T) -> Double): List<T> {
    val result = toList()
    result.sortStableInPlace { a, b -> selector(b).compareTo(selector(a)) }
    return result
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.sortedByDescending(crossinline selector: (T) -> Float): List<T> {
    val result = toList()
    result.sortStableInPlace { a, b -> selector(b).compareTo(selector(a)) }
    return result
}

// ------------------------------------------------------------ with other elements

/** `xs + element`: a new list; the element comes after the elements of `xs`. */
public inline operator fun <T> Iterable<T>.plus(element: T): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(sizeHint(this) + 1)
    for (x in this) {
        result.add(x)
    }
    result.add(element)
    return result
}

/** `xs + ys`: a new list with the elements of both. Kotlin's `plus(Iterable)` wins over `plus(element)` when the argument is a collection of `T`. */
public inline operator fun <T> Iterable<T>.plus(elements: Iterable<T>): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(sizeHint(this) + sizeHint(elements))
    for (x in this) {
        result.add(x)
    }
    for (x in elements) {
        result.add(x)
    }
    return result
}

/** `xs - element`: a new list without the first element equal to [element]. */
public inline operator fun <T> Iterable<T>.minus(element: T): List<T> {
    val result = mutableListOf<T>()
    var removed = false
    for (x in this) {
        if (!removed && x == element) {
            removed = true
        } else {
            result.add(x)
        }
    }
    return result
}

/** `xs - ys`: a new list without the elements that are in [elements] (every occurrence), which are read first, as in Kotlin (P-873). */
public inline operator fun <T> Iterable<T>.minus(elements: Iterable<T>): List<T> {
    val other = elements.toList()
    val result = mutableListOf<T>()
    for (x in this) {
        if (!other.contains(x)) {
            result.add(x)
        }
    }
    return result
}

/** `xs + array` (P-873): a new list with the elements of both. */
public inline operator fun <T> Iterable<T>.plus(elements: Array<out T>): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(sizeHint(this) + elements.size)
    for (x in this) {
        result.add(x)
    }
    for (x in elements) {
        result.add(x)
    }
    return result
}

/** `xs + sequence` (P-873): a new list with the elements of both; the sequence is walked now. */
public inline operator fun <T> Iterable<T>.plus(elements: Sequence<T>): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(sizeHint(this))
    for (x in this) {
        result.add(x)
    }
    for (x in elements) {
        result.add(x)
    }
    return result
}

/** `xs - array` (P-873): a new list without the elements that are in [elements] (every occurrence). */
public inline operator fun <T> Iterable<T>.minus(elements: Array<out T>): List<T> {
    val result = mutableListOf<T>()
    for (x in this) {
        if (!elements.contains(x)) {
            result.add(x)
        }
    }
    return result
}

/** `xs - sequence` (P-873): the sequence is walked first, once. */
public inline operator fun <T> Iterable<T>.minus(elements: Sequence<T>): List<T> {
    val other = elements.toList()
    val result = mutableListOf<T>()
    for (x in this) {
        if (!other.contains(x)) {
            result.add(x)
        }
    }
    return result
}

/** The elements of both as a new set. */
public inline infix fun <T> Iterable<T>.union(other: Iterable<T>): Set<T> {
    val result = mutableSetOf<T>()
    for (element in this) {
        result.add(element)
    }
    for (element in other) {
        result.add(element)
    }
    return result
}

/** The elements that are in both as a new set. */
public inline infix fun <T> Iterable<T>.intersect(other: Iterable<T>): Set<T> {
    val others = other.toSet()
    val result = mutableSetOf<T>()
    for (element in this) {
        if (others.contains(element)) {
            result.add(element)
        }
    }
    return result
}

/** The elements that are not in [other] as a new set. */
public inline infix fun <T> Iterable<T>.subtract(other: Iterable<T>): Set<T> {
    val result = toMutableSet()
    for (element in other) {
        result.remove(element)
    }
    return result
}

/** True when every element of [elements] is in the collection, by the equality of `==` (P-176). */
public inline fun <T> Collection<T>.containsAll(elements: Collection<T>): Boolean {
    for (x in elements) {
        if (!contains(x)) {
            return false
        }
    }
    return true
}

// ------------------------------------------------------------ text
public inline fun <T> Iterable<T>.joinToString(separator: String = ", ", prefix: String = "", postfix: String = ""): String {
    val joined = StringBuilder()
    if (prefix != "") {
        joined.append(prefix)
    }
    var first = true
    for (element in this) {
        if (!first) {
            joined.append(separator)
        }
        first = false
        joined.append("${element}")
    }
    if (postfix != "") {
        joined.append(postfix)
    }
    return joined.toString()
}

public inline fun <T> Iterable<T>.joinToString(
    separator: String = ", ",
    prefix: String = "",
    postfix: String = "",
    transform: (T) -> String,
): String {
    val joined = StringBuilder()
    if (prefix != "") {
        joined.append(prefix)
    }
    var first = true
    for (element in this) {
        if (!first) {
            joined.append(separator)
        }
        first = false
        joined.append(transform(element))
    }
    if (postfix != "") {
        joined.append(postfix)
    }
    return joined.toString()
}

// ------------------------------------------------------------ more lookups (P-498)

/** The one element, or `null` when there is none or more than one. */
public inline fun <T> Collection<T>.singleOrNull(): T? = if (size == 1) first() else null

public inline fun <T> Iterable<T>.singleOrNull(): T? {
    var single: T? = null
    val elements = iterator()
    if (elements.hasNext()) {
        single = elements.next()
        if (elements.hasNext()) {
            single = null
        }
    }
    return single
}

public inline fun <T> Iterable<T>.singleOrNull(predicate: (T) -> Boolean): T? {
    var single: T? = null
    var found = false
    for (element in this) {
        if (predicate(element)) {
            if (found) {
                single = null
                break
            }
            single = element
            found = true
        }
    }
    return single
}

public inline fun <T> Iterable<T>.elementAtOrNull(index: Int): T? {
    var found: T? = null
    var count = 0
    if (index >= 0) {
        for (element in this) {
            if (count == index) {
                found = element
                break
            }
            count++
        }
    }
    return found
}

public inline fun <T> Iterable<T>.elementAtOrElse(index: Int, defaultValue: (Int) -> T): T {
    var found: T
    var count = 0
    var reached = false
    if (index >= 0) {
        for (element in this) {
            if (count == index) {
                found = element
                reached = true
                break
            }
            count++
        }
    }
    if (!reached) {
        found = defaultValue(index)
    }
    return found
}

public inline fun <T> Iterable<T>.findLast(predicate: (T) -> Boolean): T? = lastOrNull(predicate)

public inline fun <T> Iterable<T>.indexOfLast(predicate: (T) -> Boolean): Int {
    var found = -1
    for ((index, element) in withIndex()) {
        if (predicate(element)) {
            found = index
        }
    }
    return found
}

/** The first result of [transform] that is not `null`; the walk stops there. */
public inline fun <T, R : Any> Iterable<T>.firstNotNullOfOrNull(transform: (T) -> R?): R? {
    var found: R? = null
    for (element in this) {
        val value = transform(element)
        if (value != null) {
            found = value
            break
        }
    }
    return found
}

public inline fun <T, R : Any> Iterable<T>.firstNotNullOf(transform: (T) -> R?): R {
    val found = firstNotNullOfOrNull(transform)
    if (found == null) {
        panicEmptyCollection("No element of the collection was transformed to a non-null value.")
    }
    return found!!
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, R : Comparable<R>> Iterable<T>.minOfOrNull(selector: (T) -> R): R? {
    var found = false
    var best: R
    for (element in this) {
        val value = selector(element)
        if (!found || value < best) {
            best = value
            found = true
        }
    }
    return if (found) best else null
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.minOfOrNull(selector: (T) -> Double): Double? {
    var found = false
    var best: Double
    for (element in this) {
        val value = selector(element)
        best = if (found) minOf(best, value) else value
        found = true
    }
    return if (found) best else null
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.minOfOrNull(selector: (T) -> Float): Float? {
    var found = false
    var best: Float
    for (element in this) {
        val value = selector(element)
        best = if (found) minOf(best, value) else value
        found = true
    }
    return if (found) best else null
}

// ------------------------------------------------------------ more numbers (P-498): `Byte` and `Short` add up to an `Int`, a `Float` stays a `Float`

public inline fun Iterable<Byte>.sum(): Int {
    var total = 0
    for (element in this) {
        total += element.toInt()
    }
    return total
}

public inline fun Iterable<Short>.sum(): Int {
    var total = 0
    for (element in this) {
        total += element.toInt()
    }
    return total
}

public inline fun Iterable<Float>.sum(): Float {
    var total = 0.0f
    for (element in this) {
        total += element
    }
    return total
}

public inline fun Iterable<UByte>.sum(): UInt {
    var total = 0u
    for (element in this) {
        total += element.toUInt()
    }
    return total
}

public inline fun Iterable<UShort>.sum(): UInt {
    var total = 0u
    for (element in this) {
        total += element.toUInt()
    }
    return total
}

public inline fun Iterable<UInt>.sum(): UInt {
    var total = 0u
    for (element in this) {
        total += element
    }
    return total
}

public inline fun Iterable<ULong>.sum(): ULong {
    var total: ULong = 0u
    for (element in this) {
        total += element
    }
    return total
}

public inline fun Iterable<Byte>.average(): Double {
    var total = 0.0
    var count = 0
    for (element in this) {
        total += element.toDouble()
        count++
    }
    return total / count.toDouble()
}

public inline fun Iterable<Short>.average(): Double {
    var total = 0.0
    var count = 0
    for (element in this) {
        total += element.toDouble()
        count++
    }
    return total / count.toDouble()
}

public inline fun Iterable<Float>.average(): Double {
    var total = 0.0
    var count = 0
    for (element in this) {
        total += element.toDouble()
        count++
    }
    return total / count.toDouble()
}

public inline fun <T> Iterable<T>.sumOf(selector: (T) -> UInt): UInt {
    var total = 0u
    for (element in this) {
        total += selector(element)
    }
    return total
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.sumOf(selector: (T) -> ULong): ULong {
    var total: ULong = 0u
    for (element in this) {
        total += selector(element)
    }
    return total
}

// ------------------------------------------------------------ folds with an index and running ones (P-498)

public inline fun <T, R> Iterable<T>.foldIndexed(initial: R, operation: (index: Int, acc: R, T) -> R): R {
    var accumulator = initial
    for ((index, element) in withIndex()) {
        accumulator = operation(index, accumulator, element)
    }
    return accumulator
}

public inline fun <S, T : S> Iterable<T>.reduceIndexed(operation: (index: Int, acc: S, T) -> S): S {
    var found = false
    var accumulator: S
    for ((index, element) in withIndex()) {
        if (found) {
            accumulator = operation(index, accumulator, element)
        } else {
            accumulator = element
            found = true
        }
    }
    if (!found) {
        panicUnsupportedOperation("Empty collection can't be reduced.")
    }
    return accumulator
}

public inline fun <S, T : S> Iterable<T>.reduceIndexedOrNull(operation: (index: Int, acc: S, T) -> S): S? {
    var found = false
    var accumulator: S
    for ((index, element) in withIndex()) {
        if (found) {
            accumulator = operation(index, accumulator, element)
        } else {
            accumulator = element
            found = true
        }
    }
    return if (found) accumulator else null
}

public inline fun <T, R> Iterable<T>.runningFold(initial: R, operation: (acc: R, T) -> R): List<R> {
    var accumulator = initial
    val result = mutableListOf<R>()
    result.ensureCapacity(sizeHint(this) + 1)
    result.add(accumulator)
    for (element in this) {
        accumulator = operation(accumulator, element)
        result.add(accumulator)
    }
    return result
}

public inline fun <T, R> Iterable<T>.runningFoldIndexed(initial: R, operation: (index: Int, acc: R, T) -> R): List<R> {
    var accumulator = initial
    val result = mutableListOf<R>()
    result.ensureCapacity(sizeHint(this) + 1)
    result.add(accumulator)
    for ((index, element) in withIndex()) {
        accumulator = operation(index, accumulator, element)
        result.add(accumulator)
    }
    return result
}

public inline fun <T, R> Iterable<T>.scan(initial: R, operation: (acc: R, T) -> R): List<R> = runningFold(initial, operation)

public inline fun <T, R> Iterable<T>.scanIndexed(initial: R, operation: (index: Int, acc: R, T) -> R): List<R> = runningFoldIndexed(initial, operation)

public inline fun <S, T : S> Iterable<T>.runningReduce(operation: (acc: S, T) -> S): List<S> {
    var found = false
    var accumulator: S
    val result = mutableListOf<S>()
    result.ensureCapacity(sizeHint(this))
    for (element in this) {
        if (found) {
            accumulator = operation(accumulator, element)
        } else {
            accumulator = element
            found = true
        }
        result.add(accumulator)
    }
    return result
}

public inline fun <S, T : S> Iterable<T>.runningReduceIndexed(operation: (index: Int, acc: S, T) -> S): List<S> {
    var found = false
    var accumulator: S
    val result = mutableListOf<S>()
    result.ensureCapacity(sizeHint(this))
    for ((index, element) in withIndex()) {
        if (found) {
            accumulator = operation(index, accumulator, element)
        } else {
            accumulator = element
            found = true
        }
        result.add(accumulator)
    }
    return result
}

// ------------------------------------------------------------ more transforms (P-498)

public inline fun <T, R : Any> Iterable<T>.mapIndexedNotNull(transform: (index: Int, T) -> R?): List<R> {
    val result = mutableListOf<R>()
    for ((index, element) in withIndex()) {
        val value = transform(index, element)
        if (value != null) {
            result.add(value!!)
        }
    }
    return result
}

/** A `transform` that gives a `Set` or an `Iterable` of the program (a `List` has the form above). */
@OverloadResolutionByLambdaReturnType
public inline fun <T, R> Iterable<T>.flatMap(transform: (T) -> Set<R>): List<R> {
    val result = mutableListOf<R>()
    for (element in this) {
        for (inner in transform(element)) {
            result.add(inner)
        }
    }
    return result
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, R> Iterable<T>.flatMap(transform: (T) -> Iterable<R>): List<R> {
    val result = mutableListOf<R>()
    for (element in this) {
        for (inner in transform(element)) {
            result.add(inner)
        }
    }
    return result
}

/** P-835: `transform` gives a `Sequence`; it is walked to its end before the next element of the receiver. */
@OverloadResolutionByLambdaReturnType
public inline fun <T, R> Iterable<T>.flatMap(transform: (T) -> Sequence<R>): List<R> {
    val result = mutableListOf<R>()
    for (element in this) {
        for (inner in transform(element)) {
            result.add(inner)
        }
    }
    return result
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, R> Iterable<T>.flatMapIndexed(transform: (index: Int, T) -> List<R>): List<R> {
    val result = mutableListOf<R>()
    for ((index, element) in withIndex()) {
        for (inner in transform(index, element)) {
            result.add(inner)
        }
    }
    return result
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, R> Iterable<T>.flatMapIndexed(transform: (index: Int, T) -> Set<R>): List<R> {
    val result = mutableListOf<R>()
    for ((index, element) in withIndex()) {
        for (inner in transform(index, element)) {
            result.add(inner)
        }
    }
    return result
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, R> Iterable<T>.flatMapIndexed(transform: (index: Int, T) -> Iterable<R>): List<R> {
    val result = mutableListOf<R>()
    for ((index, element) in withIndex()) {
        for (inner in transform(index, element)) {
            result.add(inner)
        }
    }
    return result
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, R> Iterable<T>.flatMapIndexed(transform: (index: Int, T) -> Sequence<R>): List<R> {
    val result = mutableListOf<R>()
    for ((index, element) in withIndex()) {
        for (inner in transform(index, element)) {
            result.add(inner)
        }
    }
    return result
}

public inline fun <T> Iterable<T>.dropWhile(predicate: (T) -> Boolean): List<T> {
    val result = mutableListOf<T>()
    var dropping = true
    for (element in this) {
        if (dropping && !predicate(element)) {
            dropping = false
        }
        if (!dropping) {
            result.add(element)
        }
    }
    return result
}

/** The first element of each key, in the order of the walk. */
public inline fun <T, K> Iterable<T>.distinctBy(selector: (T) -> K): List<T> {
    val seen = mutableSetOf<K>()
    val result = mutableListOf<T>()
    for (element in this) {
        val key = selector(element)
        if (!seen.contains(key)) {
            seen.add(key)
            result.add(element)
        }
    }
    return result
}

public inline fun <T : Any> Iterable<T?>.requireNoNulls(): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(sizeHint(this))
    for (element in this) {
        if (element == null) {
            throw IllegalArgumentException("null element found in ${this}.")
        }
        result.add(element!!)
    }
    return result
}

public inline fun <T, C : Iterable<T>> C.onEachIndexed(action: (index: Int, T) -> Unit): C {
    for ((index, element) in withIndex()) {
        action(index, element)
    }
    return this
}

public inline fun <T> Iterable<T>.zipWithNext(): List<Pair<T, T>> = zipWithNext { a, b -> Pair(a, b) }

/** [transform] of each two neighbours. */
public inline fun <T, R> Iterable<T>.zipWithNext(transform: (a: T, b: T) -> R): List<R> {
    val result = mutableListOf<R>()
    var found = false
    var previous: T
    for (element in this) {
        if (found) {
            result.add(transform(previous, element))
        }
        previous = element
        found = true
    }
    return result
}

/** [transform] of each chunk; the list it is given is a new one (Kotlin reuses one, which is only valid inside the lambda). */
public inline fun <T, R> Iterable<T>.chunked(size: Int, transform: (List<T>) -> R): List<R> = toList().chunked(size, transform)

public inline fun <T> Iterable<T>.windowed(size: Int, step: Int, partialWindows: Boolean = false): List<List<T>> = toList().windowed(size, step, partialWindows)

public inline fun <T, R> Iterable<T>.windowed(size: Int, step: Int = 1, partialWindows: Boolean = false, transform: (List<T>) -> R): List<R> =
    toList().windowed(size, step, partialWindows, transform)

// ------------------------------------------------------------ groups and maps (P-498)

/** As `groupBy`, with the value of each element from [valueTransform]. */
public inline fun <T, K, V> Iterable<T>.groupBy(keySelector: (T) -> K, valueTransform: (T) -> V): Map<K, List<V>> {
    val groups = mutableMapOf<K, List<V>>()
    for (element in this) {
        val key = keySelector(element)
        groups[key] = listWithAppended(groups.getOrZero(key), valueTransform(element))
    }
    return groups
}

public inline fun <T, K, V> Iterable<T>.associateBy(keySelector: (T) -> K, valueTransform: (T) -> V): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for (element in this) {
        result[keySelector(element)] = valueTransform(element)
    }
    return result
}

public inline fun <T, K, M : MutableMapLike<in K, MutableList<T>>> Iterable<T>.groupByTo(destination: M, keySelector: (T) -> K): M {
    for (element in this) {
        val key = keySelector(element)
        destination.getOrPut(key) { mutableListOf<T>() }.add(element)
    }
    return destination
}

/** P-885: the key is looked up before [valueTransform] runs, as in Kotlin. */
public inline fun <T, K, V, M : MutableMapLike<in K, MutableList<V>>> Iterable<T>.groupByTo(destination: M, keySelector: (T) -> K, valueTransform: (T) -> V): M {
    for (element in this) {
        val key = keySelector(element)
        destination.getOrPut(key) { mutableListOf<V>() }.add(valueTransform(element))
    }
    return destination
}

public inline fun <T, K, V, M : MutableMapLike<in K, in V>> Iterable<T>.associateTo(destination: M, transform: (T) -> Pair<K, V>): M {
    for (element in this) {
        val pair = transform(element)
        destination[pair.first] = pair.second
    }
    return destination
}

public inline fun <T, K, M : MutableMapLike<in K, in T>> Iterable<T>.associateByTo(destination: M, keySelector: (T) -> K): M {
    for (element in this) {
        destination[keySelector(element)] = element
    }
    return destination
}

public inline fun <T, V, M : MutableMapLike<in T, in V>> Iterable<T>.associateWithTo(destination: M, valueSelector: (T) -> V): M {
    for (element in this) {
        destination[element] = valueSelector(element)
    }
    return destination
}

/** A new map of the pairs; the last pair of a key wins. */
public inline fun <K, V> Iterable<Pair<K, V>>.toMap(): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for (pair in this) {
        result[pair.first] = pair.second
    }
    return result
}

public inline fun <K, V, M : MutableMapLike<in K, in V>> Iterable<Pair<K, V>>.toMap(destination: M): M {
    for (pair in this) {
        destination[pair.first] = pair.second
    }
    return destination
}

/** The elements with the keys of [keySelector], for `eachCount()`, `fold`, `reduce` and `aggregate`. The elements are a list already when those walk them. */
public inline fun <T, K> Iterable<T>.groupingBy(noinline keySelector: (T) -> K): Grouping<T, K> = groupingOf(toList(), keySelector)

public inline fun <T, K> List<T>.groupingBy(noinline keySelector: (T) -> K): Grouping<T, K> = groupingOf(this, keySelector)

// ------------------------------------------------------------ to a destination (P-498)

public inline fun <T, C : MutableList<in T>> Iterable<T>.toCollection(destination: C): C {
    for (element in this) {
        destination.add(element)
    }
    return destination
}

public inline fun <T, C : MutableSetLike<in T>> Iterable<T>.toCollection(destination: C): C {
    for (element in this) {
        destination.add(element)
    }
    return destination
}

public inline fun <T, R, C : MutableList<in R>> Iterable<T>.mapTo(destination: C, transform: (T) -> R): C {
    for (element in this) {
        destination.add(transform(element))
    }
    return destination
}

public inline fun <T, R, C : MutableSetLike<in R>> Iterable<T>.mapTo(destination: C, transform: (T) -> R): C {
    for (element in this) {
        destination.add(transform(element))
    }
    return destination
}

public inline fun <T, R, C : MutableList<in R>> Iterable<T>.mapIndexedTo(destination: C, transform: (index: Int, T) -> R): C {
    for ((index, element) in withIndex()) {
        destination.add(transform(index, element))
    }
    return destination
}

public inline fun <T, R : Any, C : MutableList<in R>> Iterable<T>.mapNotNullTo(destination: C, transform: (T) -> R?): C {
    for (element in this) {
        val value = transform(element)
        if (value != null) {
            destination.add(value!!)
        }
    }
    return destination
}

public inline fun <T, R : Any, C : MutableSetLike<in R>> Iterable<T>.mapNotNullTo(destination: C, transform: (T) -> R?): C {
    for (element in this) {
        val value = transform(element)
        if (value != null) {
            destination.add(value!!)
        }
    }
    return destination
}

public inline fun <T, C : MutableList<in T>> Iterable<T>.filterTo(destination: C, predicate: (T) -> Boolean): C {
    for (element in this) {
        if (predicate(element)) {
            destination.add(element)
        }
    }
    return destination
}

public inline fun <T, C : MutableSetLike<in T>> Iterable<T>.filterTo(destination: C, predicate: (T) -> Boolean): C {
    for (element in this) {
        if (predicate(element)) {
            destination.add(element)
        }
    }
    return destination
}

public inline fun <T, C : MutableList<in T>> Iterable<T>.filterNotTo(destination: C, predicate: (T) -> Boolean): C {
    for (element in this) {
        if (!predicate(element)) {
            destination.add(element)
        }
    }
    return destination
}

public inline fun <T, C : MutableSetLike<in T>> Iterable<T>.filterNotTo(destination: C, predicate: (T) -> Boolean): C {
    for (element in this) {
        if (!predicate(element)) {
            destination.add(element)
        }
    }
    return destination
}

public inline fun <T, C : MutableList<in T>> Iterable<T>.filterIndexedTo(destination: C, predicate: (index: Int, T) -> Boolean): C {
    for ((index, element) in withIndex()) {
        if (predicate(index, element)) {
            destination.add(element)
        }
    }
    return destination
}

public inline fun <T : Any, C : MutableList<in T>> Iterable<T?>.filterNotNullTo(destination: C): C {
    for (element in this) {
        if (element != null) {
            destination.add(element!!)
        }
    }
    return destination
}

public inline fun <T, R, C : MutableList<in R>> Iterable<T>.flatMapTo(destination: C, transform: (T) -> List<R>): C {
    for (element in this) {
        for (inner in transform(element)) {
            destination.add(inner)
        }
    }
    return destination
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, R, C : MutableList<in R>> Iterable<T>.flatMapTo(destination: C, transform: (T) -> Set<R>): C {
    for (element in this) {
        for (inner in transform(element)) {
            destination.add(inner)
        }
    }
    return destination
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, R, C : MutableList<in R>> Iterable<T>.flatMapTo(destination: C, transform: (T) -> Iterable<R>): C {
    for (element in this) {
        for (inner in transform(element)) {
            destination.add(inner)
        }
    }
    return destination
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, R, C : MutableList<in R>> Iterable<T>.flatMapTo(destination: C, transform: (T) -> Sequence<R>): C {
    for (element in this) {
        for (inner in transform(element)) {
            destination.add(inner)
        }
    }
    return destination
}

public inline fun <T, R, C : MutableSetLike<in R>> Iterable<T>.flatMapTo(destination: C, transform: (T) -> List<R>): C {
    for (element in this) {
        for (inner in transform(element)) {
            destination.add(inner)
        }
    }
    return destination
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, R, C : MutableSetLike<in R>> Iterable<T>.flatMapTo(destination: C, transform: (T) -> Set<R>): C {
    for (element in this) {
        for (inner in transform(element)) {
            destination.add(inner)
        }
    }
    return destination
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, R, C : MutableSetLike<in R>> Iterable<T>.flatMapTo(destination: C, transform: (T) -> Iterable<R>): C {
    for (element in this) {
        for (inner in transform(element)) {
            destination.add(inner)
        }
    }
    return destination
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, R, C : MutableSetLike<in R>> Iterable<T>.flatMapTo(destination: C, transform: (T) -> Sequence<R>): C {
    for (element in this) {
        for (inner in transform(element)) {
            destination.add(inner)
        }
    }
    return destination
}

// ------------------------------------------------------------ small ones (P-498)

public inline fun <T> Iterable<T>.toHashSet(): MutableSet<T> = toMutableSet()

/** The collection itself as an `Iterable`. */
public inline fun <T> Iterable<T>.asIterable(): Iterable<T> = this

public inline fun <T> Iterable<T>.plusElement(element: T): List<T> = plus(element)

public inline fun <T> Iterable<T>.minusElement(element: T): List<T> = minus(element)

// ------------------------------------------------------------ text with a limit (P-498); `limit` is what makes these the overloads of a call

public inline fun <T> Iterable<T>.joinToString(separator: String = ", ", prefix: String = "", postfix: String = "", limit: Int, truncated: String = "..."): String {
    val joined = StringBuilder()
    joinTo(joined, separator, prefix, postfix, limit, truncated)
    return joined.toString()
}

public inline fun <T> Iterable<T>.joinToString(
    separator: String = ", ",
    prefix: String = "",
    postfix: String = "",
    limit: Int,
    truncated: String = "...",
    transform: (T) -> String,
): String {
    val joined = StringBuilder()
    joinTo(joined, separator, prefix, postfix, limit, truncated, transform)
    return joined.toString()
}

/** Writes the text of [joinToString] into [buffer] and returns it. With a [limit] of 0 or more, at most that many elements are written, then [truncated]. */
public inline fun <T> Iterable<T>.joinTo(
    buffer: StringBuilder,
    separator: String = ", ",
    prefix: String = "",
    postfix: String = "",
    limit: Int = -1,
    truncated: String = "...",
): StringBuilder {
    buffer.append(prefix)
    var count = 0
    for (element in this) {
        count++
        if (count > 1) {
            buffer.append(separator)
        }
        if (limit >= 0 && count > limit) {
            break
        }
        buffer.append("${element}")
    }
    if (limit >= 0 && count > limit) {
        buffer.append(truncated)
    }
    buffer.append(postfix)
    return buffer
}

public inline fun <T> Iterable<T>.joinTo(
    buffer: StringBuilder,
    separator: String = ", ",
    prefix: String = "",
    postfix: String = "",
    limit: Int = -1,
    truncated: String = "...",
    transform: (T) -> String,
): StringBuilder {
    buffer.append(prefix)
    var count = 0
    for (element in this) {
        count++
        if (count > 1) {
            buffer.append(separator)
        }
        if (limit >= 0 && count > limit) {
            break
        }
        buffer.append(transform(element))
    }
    if (limit >= 0 && count > limit) {
        buffer.append(truncated)
    }
    buffer.append(postfix)
    return buffer
}
