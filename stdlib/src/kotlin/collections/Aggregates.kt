@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.collections

import gokotlin.internal.GoIntrinsic

// Collection aggregates and search (S2-05). Inline Kotlin over `List<T>`: a reduction is a loop over the elements with a local
// accumulator, an early exit (`any`, `all`, `first(predicate)`, `indexOfFirst`) is a `break`, so no full scan is made and no
// lambda or stdlib call remains. The nullable forms (`firstOrNull`, `find`, `minOrNull`, `reduceOrNull`, ...) are S3-09: the same loops,
// an empty result is `null` (a `*int` for `Int`, `nil` for a class reference).

/** Throws Kotlin's `NoSuchElementException` with [message] (S4-08): the failure of `first()`, `max()`, `single()` and the like on no element. */
@GoIntrinsic("panic(`github.com/CaspianVahagn/gokotlin/rt`.NewNoSuchElementException(`github.com/CaspianVahagn/gokotlin/rt`.Ptr(\$0), nil))")
public fun panicEmptyCollection(message: String): Nothing

/** Throws Kotlin's `UnsupportedOperationException` with [message] (S4-08): `reduce` on an empty list. */
@GoIntrinsic("panic(`github.com/CaspianVahagn/gokotlin/rt`.NewUnsupportedOperationException(`github.com/CaspianVahagn/gokotlin/rt`.Ptr(\$0), nil))")
public fun panicUnsupportedOperation(message: String): Nothing

public inline fun <T, R> List<T>.fold(initial: R, operation: (acc: R, T) -> R): R {
    var accumulator = initial
    for (element in this) {
        accumulator = operation(accumulator, element)
    }
    return accumulator
}

/** Fails on an empty list (Kotlin: `UnsupportedOperationException`, S4-08). */
public inline fun <S, T : S> List<T>.reduce(operation: (acc: S, T) -> S): S {
    if (isEmpty()) {
        panicUnsupportedOperation("Empty collection can't be reduced.")
    }
    var accumulator: S = this[0]
    for (i in 1 until size) {
        accumulator = operation(accumulator, this[i])
    }
    return accumulator
}

public inline fun <T> List<T>.any(): Boolean = size > 0

public inline fun <T> List<T>.any(predicate: (T) -> Boolean): Boolean {
    var found = false
    for (element in this) {
        if (predicate(element)) {
            found = true
            break
        }
    }
    return found
}

public inline fun <T> List<T>.none(): Boolean = size == 0

public inline fun <T> List<T>.none(predicate: (T) -> Boolean): Boolean {
    var found = false
    for (element in this) {
        if (predicate(element)) {
            found = true
            break
        }
    }
    return !found
}

public inline fun <T> List<T>.all(predicate: (T) -> Boolean): Boolean {
    var holds = true
    for (element in this) {
        if (!predicate(element)) {
            holds = false
            break
        }
    }
    return holds
}

public inline fun <T> List<T>.count(): Int = size

public inline fun <T> List<T>.count(predicate: (T) -> Boolean): Int {
    var total = 0
    for (element in this) {
        if (predicate(element)) {
            total += 1
        }
    }
    return total
}

/** Fails on an empty list (Kotlin: `NoSuchElementException`, S4-02). */
public inline fun <T> List<T>.first(): T {
    if (isEmpty()) {
        panicEmptyCollection("List is empty.")
    }
    return this[0]
}

/** The first element for which [predicate] holds; the scan stops there. Fails when there is none (S4-02). */
public inline fun <T> List<T>.first(predicate: (T) -> Boolean): T {
    for (element in this) {
        if (predicate(element)) {
            return element
        }
    }
    panicEmptyCollection("Collection contains no element matching the predicate.")
}

/** Fails on an empty list (Kotlin: `NoSuchElementException`, S4-02). */
public inline fun <T> List<T>.last(): T {
    if (isEmpty()) {
        panicEmptyCollection("List is empty.")
    }
    return this[size - 1]
}

/** The last element for which [predicate] holds; the scan runs from the end and stops there. Fails when there is none (S4-02). */
public inline fun <T> List<T>.last(predicate: (T) -> Boolean): T {
    for (i in 0 until size) {
        val element = this[size - 1 - i]
        if (predicate(element)) {
            return element
        }
    }
    panicEmptyCollection("Collection contains no element matching the predicate.")
}

/** The one element of the list (P-258); none throws `NoSuchElementException`, more than one `IllegalArgumentException`, with Kotlin's messages. */
public inline fun <T> List<T>.single(): T {
    if (isEmpty()) {
        panicEmptyCollection("List is empty.")
    }
    if (size > 1) {
        throw IllegalArgumentException("List has more than one element.")
    }
    return this[0]
}

/**
 * The one element for which [predicate] holds (P-258); the scan stops at a second match, which throws `IllegalArgumentException`, and no match throws
 * `NoSuchElementException`, with the messages of Kotlin's (`Iterable`) `single`.
 */
public inline fun <T> List<T>.single(predicate: (T) -> Boolean): T {
    var index = -1
    for (i in 0 until size) {
        if (predicate(this[i])) {
            if (index >= 0) {
                throw IllegalArgumentException("Collection contains more than one matching element.")
            }
            index = i
        }
    }
    if (index < 0) {
        panicEmptyCollection("Collection contains no element matching the predicate.")
    }
    return this[index]
}

/** The index of the first element for which [predicate] holds, or -1 (Kotlin's `indexOfFirst`). */
public inline fun <T> List<T>.indexOfFirst(predicate: (T) -> Boolean): Int {
    var index = -1
    for (i in 0 until size) {
        if (predicate(this[i])) {
            index = i
            break
        }
    }
    return index
}

/** Fails on an empty list (Kotlin: `NoSuchElementException`, S4-02). */
public inline fun <T : Comparable<T>> List<T>.min(): T {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = this[0]
    for (element in this) {
        if (element < best) {
            best = element
        }
    }
    return best
}

/** Fails on an empty list (Kotlin: `NoSuchElementException`, S4-02). */
public inline fun <T : Comparable<T>> List<T>.max(): T {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = this[0]
    for (element in this) {
        if (element > best) {
            best = element
        }
    }
    return best
}

/** As [List.min] of `Double`s: NaN if any element is NaN, -0.0 is less than 0.0 (Go's `min`, as Kotlin; P-402). */
public inline fun List<Double>.min(): Double {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = this[0]
    for (element in this) {
        best = minOf(best, element)
    }
    return best
}

/** As [List.max] of `Double`s: NaN if any element is NaN, -0.0 is less than 0.0 (Go's `max`, as Kotlin; P-402). */
public inline fun List<Double>.max(): Double {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = this[0]
    for (element in this) {
        best = maxOf(best, element)
    }
    return best
}

/** As [List.minOrNull] of `Double`s: NaN if any element is NaN, -0.0 is less than 0.0 (P-402). */
public inline fun List<Double>.minOrNull(): Double? {
    if (isEmpty()) {
        return null
    }
    var best = this[0]
    for (element in this) {
        best = minOf(best, element)
    }
    return best
}

/** As [List.maxOrNull] of `Double`s: NaN if any element is NaN, -0.0 is less than 0.0 (P-402). */
public inline fun List<Double>.maxOrNull(): Double? {
    if (isEmpty()) {
        return null
    }
    var best = this[0]
    for (element in this) {
        best = maxOf(best, element)
    }
    return best
}

/** As [List.min] of `Float`s: NaN if any element is NaN, -0.0 is less than 0.0 (Go's `min`, as Kotlin; P-402). */
public inline fun List<Float>.min(): Float {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = this[0]
    for (element in this) {
        best = minOf(best, element)
    }
    return best
}

/** As [List.max] of `Float`s: NaN if any element is NaN, -0.0 is less than 0.0 (Go's `max`, as Kotlin; P-402). */
public inline fun List<Float>.max(): Float {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = this[0]
    for (element in this) {
        best = maxOf(best, element)
    }
    return best
}

/** As [List.minOrNull] of `Float`s: NaN if any element is NaN, -0.0 is less than 0.0 (P-402). */
public inline fun List<Float>.minOrNull(): Float? {
    if (isEmpty()) {
        return null
    }
    var best = this[0]
    for (element in this) {
        best = minOf(best, element)
    }
    return best
}

/** As [List.maxOrNull] of `Float`s: NaN if any element is NaN, -0.0 is less than 0.0 (P-402). */
public inline fun List<Float>.maxOrNull(): Float? {
    if (isEmpty()) {
        return null
    }
    var best = this[0]
    for (element in this) {
        best = maxOf(best, element)
    }
    return best
}

/** The first element with the smallest key; fails on an empty list (S4-02). Double and Float keys have their own overloads below (NaN ordering, P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> List<T>.minBy(selector: (T) -> K): T {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = this[0]
    var bestKey = selector(best)
    for (i in 1 until size) {
        val key = selector(this[i])
        if (key < bestKey) {
            best = this[i]
            bestKey = key
        }
    }
    return best
}

/** The first element with the largest key; fails on an empty list (S4-02). */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> List<T>.maxBy(selector: (T) -> K): T {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = this[0]
    var bestKey = selector(best)
    for (i in 1 until size) {
        val key = selector(this[i])
        if (key > bestKey) {
            best = this[i]
            bestKey = key
        }
    }
    return best
}

/** As [List.minBy] for a `Double` key: NaN is the largest key (`compareTo`, P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.minBy(selector: (T) -> Double): T {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = this[0]
    var bestKey = selector(best)
    for (i in 1 until size) {
        val key = selector(this[i])
        val order = key.compareTo(bestKey) // a variable: `key.compareTo(bestKey) > 0` would be the IEEE `key > bestKey`
        if (order < 0) {
            best = this[i]
            bestKey = key
        }
    }
    return best
}

/** As [List.minByOrNull] for a `Double` key: NaN is the largest key (`compareTo`, P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.minByOrNull(selector: (T) -> Double): T? {
    if (isEmpty()) {
        return null
    }
    var best = this[0]
    var bestKey = selector(best)
    for (i in 1 until size) {
        val key = selector(this[i])
        val order = key.compareTo(bestKey) // a variable: `key.compareTo(bestKey) > 0` would be the IEEE `key > bestKey`
        if (order < 0) {
            best = this[i]
            bestKey = key
        }
    }
    return best
}

/** As [List.maxBy] for a `Double` key: NaN is the largest key (`compareTo`, P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.maxBy(selector: (T) -> Double): T {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = this[0]
    var bestKey = selector(best)
    for (i in 1 until size) {
        val key = selector(this[i])
        val order = key.compareTo(bestKey) // a variable: `key.compareTo(bestKey) > 0` would be the IEEE `key > bestKey`
        if (order > 0) {
            best = this[i]
            bestKey = key
        }
    }
    return best
}

/** As [List.maxByOrNull] for a `Double` key: NaN is the largest key (`compareTo`, P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.maxByOrNull(selector: (T) -> Double): T? {
    if (isEmpty()) {
        return null
    }
    var best = this[0]
    var bestKey = selector(best)
    for (i in 1 until size) {
        val key = selector(this[i])
        val order = key.compareTo(bestKey) // a variable: `key.compareTo(bestKey) > 0` would be the IEEE `key > bestKey`
        if (order > 0) {
            best = this[i]
            bestKey = key
        }
    }
    return best
}

/** As [List.minBy] for a `Float` key: NaN is the largest key (`compareTo`, P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.minBy(selector: (T) -> Float): T {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = this[0]
    var bestKey = selector(best)
    for (i in 1 until size) {
        val key = selector(this[i])
        val order = key.compareTo(bestKey) // a variable: `key.compareTo(bestKey) > 0` would be the IEEE `key > bestKey`
        if (order < 0) {
            best = this[i]
            bestKey = key
        }
    }
    return best
}

/** As [List.minByOrNull] for a `Float` key: NaN is the largest key (`compareTo`, P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.minByOrNull(selector: (T) -> Float): T? {
    if (isEmpty()) {
        return null
    }
    var best = this[0]
    var bestKey = selector(best)
    for (i in 1 until size) {
        val key = selector(this[i])
        val order = key.compareTo(bestKey) // a variable: `key.compareTo(bestKey) > 0` would be the IEEE `key > bestKey`
        if (order < 0) {
            best = this[i]
            bestKey = key
        }
    }
    return best
}

/** As [List.maxBy] for a `Float` key: NaN is the largest key (`compareTo`, P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.maxBy(selector: (T) -> Float): T {
    if (isEmpty()) {
        panicEmptyCollection("Collection is empty.")
    }
    var best = this[0]
    var bestKey = selector(best)
    for (i in 1 until size) {
        val key = selector(this[i])
        val order = key.compareTo(bestKey) // a variable: `key.compareTo(bestKey) > 0` would be the IEEE `key > bestKey`
        if (order > 0) {
            best = this[i]
            bestKey = key
        }
    }
    return best
}

/** As [List.maxByOrNull] for a `Float` key: NaN is the largest key (`compareTo`, P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.maxByOrNull(selector: (T) -> Float): T? {
    if (isEmpty()) {
        return null
    }
    var best = this[0]
    var bestKey = selector(best)
    for (i in 1 until size) {
        val key = selector(this[i])
        val order = key.compareTo(bestKey) // a variable: `key.compareTo(bestKey) > 0` would be the IEEE `key > bestKey`
        if (order > 0) {
            best = this[i]
            bestKey = key
        }
    }
    return best
}

// ------------------------------------------------------------ the nullable forms (S3-09)

public inline fun <T> List<T>.firstOrNull(): T? {
    if (isEmpty()) {
        return null
    }
    return this[0]
}

/** The first element for which [predicate] holds, or `null`; the scan stops there. */
public inline fun <T> List<T>.firstOrNull(predicate: (T) -> Boolean): T? {
    for (element in this) {
        if (predicate(element)) {
            return element
        }
    }
    return null
}

public inline fun <T> List<T>.find(predicate: (T) -> Boolean): T? {
    for (element in this) {
        if (predicate(element)) {
            return element
        }
    }
    return null
}

public inline fun <T> List<T>.lastOrNull(): T? {
    if (isEmpty()) {
        return null
    }
    return this[size - 1]
}

/** The last element for which [predicate] holds, or `null`; the scan runs from the end. */
public inline fun <T> List<T>.lastOrNull(predicate: (T) -> Boolean): T? {
    for (i in 0 until size) {
        val element = this[size - 1 - i]
        if (predicate(element)) {
            return element
        }
    }
    return null
}

public inline fun <T : Comparable<T>> List<T>.minOrNull(): T? {
    if (isEmpty()) {
        return null
    }
    var best = this[0]
    for (element in this) {
        if (element < best) {
            best = element
        }
    }
    return best
}

public inline fun <T : Comparable<T>> List<T>.maxOrNull(): T? {
    if (isEmpty()) {
        return null
    }
    var best = this[0]
    for (element in this) {
        if (element > best) {
            best = element
        }
    }
    return best
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> List<T>.minByOrNull(selector: (T) -> K): T? {
    if (isEmpty()) {
        return null
    }
    var best = this[0]
    var bestKey = selector(best)
    for (i in 1 until size) {
        val key = selector(this[i])
        if (key < bestKey) {
            best = this[i]
            bestKey = key
        }
    }
    return best
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> List<T>.maxByOrNull(selector: (T) -> K): T? {
    if (isEmpty()) {
        return null
    }
    var best = this[0]
    var bestKey = selector(best)
    for (i in 1 until size) {
        val key = selector(this[i])
        if (key > bestKey) {
            best = this[i]
            bestKey = key
        }
    }
    return best
}

public inline fun <S, T : S> List<T>.reduceOrNull(operation: (acc: S, T) -> S): S? {
    if (isEmpty()) {
        return null
    }
    var accumulator: S = this[0]
    for (i in 1 until size) {
        accumulator = operation(accumulator, this[i])
    }
    return accumulator
}

// `sum` and `average` by element type: the sum of `Int` is an `Int` (wraps as Int arithmetic does), `Long` a `Long`, `Double` a `Double`.

public inline fun List<Int>.sum(): Int {
    var total = 0
    for (element in this) {
        total += element
    }
    return total
}

public inline fun List<Long>.sum(): Long {
    var total = 0L
    for (element in this) {
        total += element
    }
    return total
}

public inline fun List<Double>.sum(): Double {
    var total = 0.0
    for (element in this) {
        total += element
    }
    return total
}

/** The sum of a `Collection` (P-335); a list takes the `List` form above. */
public inline fun Collection<Int>.sum(): Int {
    var total = 0
    for (element in this) {
        total += element
    }
    return total
}

/** The sum of a set (P-335, a Go map: the walk is over the keys). */
public inline fun Set<Int>.sum(): Int {
    var total = 0
    for (element in this) {
        total += element
    }
    return total
}

/** The sum of a `Collection` (P-335); a list takes the `List` form above. */
public inline fun Collection<Long>.sum(): Long {
    var total = 0L
    for (element in this) {
        total += element
    }
    return total
}

/** The sum of a set (P-335, a Go map: the walk is over the keys). */
public inline fun Set<Long>.sum(): Long {
    var total = 0L
    for (element in this) {
        total += element
    }
    return total
}

/** The sum of a `Collection` (P-335); a list takes the `List` form above. */
public inline fun Collection<Double>.sum(): Double {
    var total = 0.0
    for (element in this) {
        total += element
    }
    return total
}

/** The sum of a set (P-335, a Go map: the walk is over the keys). */
public inline fun Set<Double>.sum(): Double {
    var total = 0.0
    for (element in this) {
        total += element
    }
    return total
}

/** The mean as a `Double`; the mean of an empty list is `0.0 / 0.0`, which is NaN in Go and in Kotlin. */
public inline fun List<Int>.average(): Double {
    var total = 0.0
    for (element in this) {
        total += element.toDouble()
    }
    return total / size.toDouble()
}

public inline fun List<Long>.average(): Double {
    var total = 0.0
    for (element in this) {
        total += element.toDouble()
    }
    return total / size.toDouble()
}

public inline fun List<Double>.average(): Double {
    var total = 0.0
    for (element in this) {
        total += element
    }
    return total / size.toDouble()
}

// `sumOf` has an `Int`, a `Long` and a `Double` overload; the type of the lambda's result picks one (`@OverloadResolutionByLambdaReturnType`, Q78).
@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.sumOf(selector: (T) -> Int): Int {
    var total = 0
    for (element in this) {
        total += selector(element)
    }
    return total
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.sumOf(selector: (T) -> Long): Long {
    var total = 0L
    for (element in this) {
        total += selector(element)
    }
    return total
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> List<T>.sumOf(selector: (T) -> Double): Double {
    var total = 0.0
    for (element in this) {
        total += selector(element)
    }
    return total
}
