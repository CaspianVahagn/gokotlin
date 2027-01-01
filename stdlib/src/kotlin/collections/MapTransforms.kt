@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.collections

import gokotlin.internal.AsksArgument
import gokotlin.internal.GoIntrinsic
import kotlin.sequences.Sequence

// Map transforms (S2-04, S2-08). The lambda of `mapValues`, `mapKeys` and `Map.filter` takes a `Map.Entry`, the Go struct value `rt.Entry[K, V]`
// that the loop makes for each pair (no allocation). Like the List transforms, the result is a new map and the loops are inline.
// The order of the entries of a Go map is random (D14).

/** A new mutable map with the entries of this one (P-161, GK-020). An inline loop, not `maps.Clone`: a nil map clones to nil, and a copy must be a usable map. */
public inline fun <K, V> MapLike<K, V>.toMutableMap(): MutableMap<K, V> {
    val result = mutableMapOf<K, V>()
    for ((key, value) in this) {
        result[key] = value
    }
    return result
}

/** A new map with the entries of this one (a copy, as in Kotlin; P-161, GK-020). */
public inline fun <K, V> MapLike<K, V>.toMap(): Map<K, V> = toMutableMap()

/** The `Map.Entry` of a key and a value: a Go struct value, made by the loops below only. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Entry[\$T0, \$T1]{Key: \$0, Value: \$1}")
public fun <K, V> mapEntry(key: K, value: V): Map.Entry<K, V>

/** `e.toPair()` (P-630): the key and the value the entry has now. */
public inline fun <K, V> Map.Entry<K, V>.toPair(): Pair<K, V> = Pair(key, value)

public inline fun <K, V> MapLike<K, V>.filter(predicate: (Map.Entry<K, V>) -> Boolean): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for ((key, value) in this) {
        if (predicate(mapEntry(key, value))) {
            result[key] = value
        }
    }
    return result
}

public inline fun <K, V, R> MapLike<K, V>.mapValues(transform: (Map.Entry<K, V>) -> R): Map<K, R> {
    val result = mutableMapOf<K, R>()
    for ((key, value) in this) {
        result[key] = transform(mapEntry(key, value))
    }
    return result
}

/** When two entries map to one key the later one wins (the order of a Go map is random, so which one is later is not defined). */
public inline fun <K, V, R> MapLike<K, V>.mapKeys(transform: (Map.Entry<K, V>) -> R): Map<R, V> {
    val result = mutableMapOf<R, V>()
    for ((key, value) in this) {
        result[transform(mapEntry(key, value))] = value
    }
    return result
}

public inline fun <K, V> MapLike<K, V>.filterKeys(predicate: (K) -> Boolean): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for ((key, value) in this) {
        if (predicate(key)) {
            result[key] = value
        }
    }
    return result
}

/** The lambda takes the entry (`forEach { (k, v) -> }` destructures it, `forEach { e -> }` keeps it); the order is that of the Go map (D14). */
public inline fun <K, V> MapLike<K, V>.forEach(action: (Map.Entry<K, V>) -> Unit) {
    for ((key, value) in this) {
        action(mapEntry(key, value))
    }
}

/** `map + (k to v)`: a new map with the entry added (an existing key gets the new value). */
public inline operator fun <K, V> MapLike<K, V>.plus(pair: Pair<K, V>): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for ((key, value) in this) {
        result[key] = value
    }
    result[pair.first] = pair.second
    return result
}

/** `a + b`: a new map with the entries of both; the entries of [map] win on a shared key. */
public inline operator fun <K, V> MapLike<K, V>.plus(map: MapLike<K, V>): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for ((key, value) in this) {
        result[key] = value
    }
    for ((key, value) in map) {
        result[key] = value
    }
    return result
}

/** `map - key`: a new map without [key]. `out K` as in Kotlin: `mapOf(listOf(1) to 2) - listOf(1)` is the form for a collection of keys (P-873). */
public inline operator fun <K, V> MapLike<out K, V>.minus(key: K): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for ((k, value) in this) {
        if (k != key) {
            result[k] = value
        }
    }
    return result
}

// Entry walks (P-305, GK-113): like `forEach`, the lambdas take the `Map.Entry`, one `for k, v := range m` loop per call, in the order of the Go map (D14).

public inline fun <K, V, R> MapLike<K, V>.map(transform: (Map.Entry<K, V>) -> R): List<R> {
    val result = mutableListOf<R>()
    result.ensureCapacity(size)
    for ((key, value) in this) {
        result.add(transform(mapEntry(key, value)))
    }
    return result
}

public inline fun <K, V, R : Any> MapLike<K, V>.mapNotNull(transform: (Map.Entry<K, V>) -> R?): List<R> {
    val result = mutableListOf<R>()
    for ((key, value) in this) {
        val mapped = transform(mapEntry(key, value))
        if (mapped != null) {
            result.add(mapped!!)
        }
    }
    return result
}

/** `transform` returns a `List` (Kotlin: `Iterable`), as for `List.flatMap`. */
public inline fun <K, V, R> MapLike<K, V>.flatMap(transform: (Map.Entry<K, V>) -> List<R>): List<R> {
    val result = mutableListOf<R>()
    for ((key, value) in this) {
        for (inner in transform(mapEntry(key, value))) {
            result.add(inner)
        }
    }
    return result
}

// P-835: the other results of the lambda, as for `Iterable.flatMap`
@OverloadResolutionByLambdaReturnType
public inline fun <K, V, R> MapLike<K, V>.flatMap(transform: (Map.Entry<K, V>) -> Set<R>): List<R> = entryWalk().flatMap(transform)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V, R> MapLike<K, V>.flatMap(transform: (Map.Entry<K, V>) -> Iterable<R>): List<R> = entryWalk().flatMap(transform)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V, R> MapLike<K, V>.flatMap(transform: (Map.Entry<K, V>) -> Sequence<R>): List<R> = entryWalk().flatMap(transform)

public inline fun <K, V, R, C : MutableList<in R>> MapLike<K, V>.flatMapTo(destination: C, transform: (Map.Entry<K, V>) -> List<R>): C = entryWalk().flatMapTo(destination, transform)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V, R, C : MutableList<in R>> MapLike<K, V>.flatMapTo(destination: C, transform: (Map.Entry<K, V>) -> Set<R>): C = entryWalk().flatMapTo(destination, transform)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V, R, C : MutableList<in R>> MapLike<K, V>.flatMapTo(destination: C, transform: (Map.Entry<K, V>) -> Iterable<R>): C = entryWalk().flatMapTo(destination, transform)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V, R, C : MutableList<in R>> MapLike<K, V>.flatMapTo(destination: C, transform: (Map.Entry<K, V>) -> Sequence<R>): C = entryWalk().flatMapTo(destination, transform)

public inline fun <K, V, R, C : MutableSetLike<in R>> MapLike<K, V>.flatMapTo(destination: C, transform: (Map.Entry<K, V>) -> List<R>): C = entryWalk().flatMapTo(destination, transform)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V, R, C : MutableSetLike<in R>> MapLike<K, V>.flatMapTo(destination: C, transform: (Map.Entry<K, V>) -> Set<R>): C = entryWalk().flatMapTo(destination, transform)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V, R, C : MutableSetLike<in R>> MapLike<K, V>.flatMapTo(destination: C, transform: (Map.Entry<K, V>) -> Iterable<R>): C = entryWalk().flatMapTo(destination, transform)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V, R, C : MutableSetLike<in R>> MapLike<K, V>.flatMapTo(destination: C, transform: (Map.Entry<K, V>) -> Sequence<R>): C = entryWalk().flatMapTo(destination, transform)

public inline fun <K, V> MapLike<K, V>.filterNot(predicate: (Map.Entry<K, V>) -> Boolean): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for ((key, value) in this) {
        if (!predicate(mapEntry(key, value))) {
            result[key] = value
        }
    }
    return result
}

public inline fun <K, V> MapLike<K, V>.filterValues(predicate: (V) -> Boolean): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for ((key, value) in this) {
        if (predicate(value)) {
            result[key] = value
        }
    }
    return result
}

/** `m.any()`, `m.none()` and `m.count()` without a predicate (P-621): `len(m) > 0`, no walk. */
public inline fun <K, V> MapLike<K, V>.any(): Boolean = !isEmpty()

public inline fun <K, V> MapLike<K, V>.none(): Boolean = isEmpty()

public inline fun <K, V> MapLike<K, V>.count(): Int = size

public inline fun <K, V> MapLike<K, V>.any(predicate: (Map.Entry<K, V>) -> Boolean): Boolean {
    for ((key, value) in this) {
        if (predicate(mapEntry(key, value))) {
            return true
        }
    }
    return false
}

public inline fun <K, V> MapLike<K, V>.all(predicate: (Map.Entry<K, V>) -> Boolean): Boolean {
    for ((key, value) in this) {
        if (!predicate(mapEntry(key, value))) {
            return false
        }
    }
    return true
}

public inline fun <K, V> MapLike<K, V>.none(predicate: (Map.Entry<K, V>) -> Boolean): Boolean {
    for ((key, value) in this) {
        if (predicate(mapEntry(key, value))) {
            return false
        }
    }
    return true
}

public inline fun <K, V> MapLike<K, V>.count(predicate: (Map.Entry<K, V>) -> Boolean): Int {
    var n = 0
    for ((key, value) in this) {
        if (predicate(mapEntry(key, value))) {
            n++
        }
    }
    return n
}

/** `key in map` (P-335, MK-25): `containsKey`. */
public inline operator fun <K, V> MapLike<K, V>.contains(key: K): Boolean = containsKey(key)

/** `m.containsValue(v)` (P-395): true when some value is equal to [value] by `==`. A loop over the values, no Go function. */
@AsksArgument
public inline fun <K, V> MapLike<K, V>.containsValue(value: V): Boolean {
    for ((_, v) in this) {
        if (v == value) {
            return true
        }
    }
    return false
}

/** `m.getOrElse(k) { v }` (P-497): the value of [key], or of [defaultValue] when the key is missing **or its value is null** (Kotlin). */
public inline fun <K, V> MapLike<K, V>.getOrElse(key: K, defaultValue: () -> V): V = this[key] ?: defaultValue()

/** `m - keys`: a new map without the keys in [keys]. */
public inline operator fun <K, V> MapLike<out K, V>.minus(keys: Iterable<K>): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for ((key, value) in this) {
        result[key] = value
    }
    for (key in keys) {
        result.remove(key)
    }
    return result
}

public inline operator fun <K, V> MapLike<out K, V>.minus(keys: Array<out K>): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for ((key, value) in this) {
        result[key] = value
    }
    for (key in keys) {
        result.remove(key)
    }
    return result
}

public inline operator fun <K, V> MapLike<out K, V>.minus(keys: Sequence<K>): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for ((key, value) in this) {
        result[key] = value
    }
    for (key in keys) {
        result.remove(key)
    }
    return result
}

/**
 * `m + pairs` (P-873): a new map with the pairs added in their order: the last one of a key wins. P-882: the pairs have types of their own ([L], [W]), since a `Map<String, Int?>` takes the
 * pairs of a `List<Pair<String, Int>>`.
 */
public inline operator fun <K, V, L : K, W : V> MapLike<K, V>.plus(pairs: Iterable<Pair<L, W>>): Map<K, V> {
    val result = toMutableMap()
    result.putAll(pairs)
    return result
}

public inline operator fun <K, V, L : K, W : V> MapLike<K, V>.plus(pairs: Array<out Pair<L, W>>): Map<K, V> {
    val result = toMutableMap()
    result.putAll(pairs)
    return result
}

public inline operator fun <K, V, L : K, W : V> MapLike<K, V>.plus(pairs: Sequence<Pair<L, W>>): Map<K, V> {
    val result = toMutableMap()
    result.putAll(pairs)
    return result
}

/** Runs [action] on each entry and returns the map itself. */
public inline fun <K, V, M : MapLike<K, V>> M.onEach(action: (Map.Entry<K, V>) -> Unit): M {
    for ((key, value) in this) {
        action(mapEntry(key, value))
    }
    return this
}

/** The first result of [transform] that is not `null`, in the order of the Go map; the walk stops there. */
public inline fun <K, V, R : Any> MapLike<K, V>.firstNotNullOfOrNull(transform: (Map.Entry<K, V>) -> R?): R? {
    for ((key, value) in this) {
        val result = transform(mapEntry(key, value))
        if (result != null) {
            return result
        }
    }
    return null
}

/** The entries as an `Iterable`, whose functions (Iterables.kt) walk the map itself where a `List` (the type of [Map.entries]) would be copied first. */
@PublishedApi
internal inline fun <K, V> MapLike<K, V>.entryWalk(): Iterable<Map.Entry<K, V>> = entries

// The largest and smallest entry (P-497): of equal ones the first in the order of the Go map (D14).

@OverloadResolutionByLambdaReturnType
public inline fun <K, V, R : Comparable<R>> MapLike<K, V>.maxBy(selector: (Map.Entry<K, V>) -> R): Map.Entry<K, V> = entryWalk().maxBy(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V, R : Comparable<R>> MapLike<K, V>.maxByOrNull(selector: (Map.Entry<K, V>) -> R): Map.Entry<K, V>? = entryWalk().maxByOrNull(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V> MapLike<K, V>.maxBy(selector: (Map.Entry<K, V>) -> Double): Map.Entry<K, V> = entryWalk().maxBy(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V> MapLike<K, V>.maxByOrNull(selector: (Map.Entry<K, V>) -> Double): Map.Entry<K, V>? = entryWalk().maxByOrNull(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V> MapLike<K, V>.maxBy(selector: (Map.Entry<K, V>) -> Float): Map.Entry<K, V> = entryWalk().maxBy(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V> MapLike<K, V>.maxByOrNull(selector: (Map.Entry<K, V>) -> Float): Map.Entry<K, V>? = entryWalk().maxByOrNull(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V, R : Comparable<R>> MapLike<K, V>.minBy(selector: (Map.Entry<K, V>) -> R): Map.Entry<K, V> = entryWalk().minBy(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V, R : Comparable<R>> MapLike<K, V>.minByOrNull(selector: (Map.Entry<K, V>) -> R): Map.Entry<K, V>? = entryWalk().minByOrNull(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V> MapLike<K, V>.minBy(selector: (Map.Entry<K, V>) -> Double): Map.Entry<K, V> = entryWalk().minBy(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V> MapLike<K, V>.minByOrNull(selector: (Map.Entry<K, V>) -> Double): Map.Entry<K, V>? = entryWalk().minByOrNull(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V> MapLike<K, V>.minBy(selector: (Map.Entry<K, V>) -> Float): Map.Entry<K, V> = entryWalk().minBy(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V> MapLike<K, V>.minByOrNull(selector: (Map.Entry<K, V>) -> Float): Map.Entry<K, V>? = entryWalk().minByOrNull(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V, R : Comparable<R>> MapLike<K, V>.maxOf(selector: (Map.Entry<K, V>) -> R): R = entryWalk().maxOf(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V> MapLike<K, V>.maxOf(selector: (Map.Entry<K, V>) -> Double): Double = entryWalk().maxOf(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V> MapLike<K, V>.maxOf(selector: (Map.Entry<K, V>) -> Float): Float = entryWalk().maxOf(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V, R : Comparable<R>> MapLike<K, V>.minOf(selector: (Map.Entry<K, V>) -> R): R = entryWalk().minOf(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V> MapLike<K, V>.minOf(selector: (Map.Entry<K, V>) -> Double): Double = entryWalk().minOf(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V> MapLike<K, V>.minOf(selector: (Map.Entry<K, V>) -> Float): Float = entryWalk().minOf(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V, R : Comparable<R>> MapLike<K, V>.maxOfOrNull(selector: (Map.Entry<K, V>) -> R): R? = entryWalk().maxOfOrNull(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V> MapLike<K, V>.maxOfOrNull(selector: (Map.Entry<K, V>) -> Double): Double? = entryWalk().maxOfOrNull(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V> MapLike<K, V>.maxOfOrNull(selector: (Map.Entry<K, V>) -> Float): Float? = entryWalk().maxOfOrNull(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V, R : Comparable<R>> MapLike<K, V>.minOfOrNull(selector: (Map.Entry<K, V>) -> R): R? = entryWalk().minOfOrNull(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V> MapLike<K, V>.minOfOrNull(selector: (Map.Entry<K, V>) -> Double): Double? = entryWalk().minOfOrNull(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <K, V> MapLike<K, V>.minOfOrNull(selector: (Map.Entry<K, V>) -> Float): Float? = entryWalk().minOfOrNull(selector)
