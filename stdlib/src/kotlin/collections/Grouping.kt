@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin.collections

import gokotlin.internal.GoIntrinsic
import gokotlin.internal.getOrZero

// `groupingBy` (P-498): the elements and the key of one, the Go struct `rt.Grouping[T, K]`. `eachCount`, `fold`, `reduce` and `aggregate` are loops over the elements
// that put the result of each key into a new map. The keys are asked for by the loop, not before.

public class Grouping<T, out K> private constructor() {
    @PublishedApi
    @get:GoIntrinsic("\$0.Elements")
    internal val elements: List<T>

    @PublishedApi
    @GoIntrinsic("\$0.KeyOf(\$1)")
    internal fun keyOf(element: T): K
}

@PublishedApi
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewGrouping(\$0, \$1)")
internal fun <T, K> groupingOf(elements: List<T>, keySelector: (T) -> K): Grouping<T, K>

public inline fun <T, K> Grouping<T, K>.eachCount(): Map<K, Int> {
    val result = mutableMapOf<K, Int>()
    for (element in elements) {
        val key = keyOf(element)
        result[key] = result.getOrZero(key) + 1
    }
    return result
}

public inline fun <T, K, R> Grouping<T, K>.fold(initialValue: R, operation: (accumulator: R, element: T) -> R): Map<K, R> {
    val result = mutableMapOf<K, R>()
    for (element in elements) {
        val key = keyOf(element)
        val accumulator = if (result.containsKey(key)) result.getOrZero(key) else initialValue
        result[key] = operation(accumulator, element)
    }
    return result
}

public inline fun <T, K, R> Grouping<T, K>.fold(
    initialValueSelector: (key: K, element: T) -> R,
    operation: (key: K, accumulator: R, element: T) -> R,
): Map<K, R> {
    val result = mutableMapOf<K, R>()
    for (element in elements) {
        val key = keyOf(element)
        val accumulator = if (result.containsKey(key)) result.getOrZero(key) else initialValueSelector(key, element)
        result[key] = operation(key, accumulator, element)
    }
    return result
}

/** The first element of a key is its first accumulator. */
public inline fun <S, T : S, K> Grouping<T, K>.reduce(operation: (key: K, accumulator: S, element: T) -> S): Map<K, S> {
    val result = mutableMapOf<K, S>()
    for (element in elements) {
        val key = keyOf(element)
        if (result.containsKey(key)) {
            result[key] = operation(key, result.getOrZero(key), element)
        } else {
            result[key] = element
        }
    }
    return result
}

public inline fun <T, K, R> Grouping<T, K>.aggregate(operation: (key: K, accumulator: R?, element: T, first: Boolean) -> R): Map<K, R> {
    val result = mutableMapOf<K, R>()
    for (element in elements) {
        val key = keyOf(element)
        val first = !result.containsKey(key)
        result[key] = operation(key, result[key], element, first)
    }
    return result
}
