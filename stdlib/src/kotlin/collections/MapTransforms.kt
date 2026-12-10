@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.collections

import gokotlin.internal.GoIntrinsic

// Map transforms (S2-04, S2-08). The lambda of `mapValues`, `mapKeys` and `Map.filter` takes a `Map.Entry`, the Go struct value `rt.Entry[K, V]`
// that the loop makes for each pair (no allocation). Like the List transforms, the result is a new map and the loops are inline.
// The order of the entries of a Go map is random (D14).

/** A new mutable map with the entries of this one (P-161, GK-020). An inline loop, not `maps.Clone`: a nil map clones to nil, and a copy must be a usable map. */
public inline fun <K, V> Map<K, V>.toMutableMap(): MutableMap<K, V> {
    val result = mutableMapOf<K, V>()
    for ((key, value) in this) {
        result[key] = value
    }
    return result
}

/** A new map with the entries of this one (a copy, as in Kotlin; P-161, GK-020). */
public inline fun <K, V> Map<K, V>.toMap(): Map<K, V> = toMutableMap()

/** The `Map.Entry` of a key and a value: a Go struct value, made by the loops below only. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Entry[\$T0, \$T1]{Key: \$0, Value: \$1}")
public fun <K, V> mapEntry(key: K, value: V): Map.Entry<K, V>

public inline fun <K, V> Map<K, V>.filter(predicate: (Map.Entry<K, V>) -> Boolean): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for ((key, value) in this) {
        if (predicate(mapEntry(key, value))) {
            result[key] = value
        }
    }
    return result
}

public inline fun <K, V, R> Map<K, V>.mapValues(transform: (Map.Entry<K, V>) -> R): Map<K, R> {
    val result = mutableMapOf<K, R>()
    for ((key, value) in this) {
        result[key] = transform(mapEntry(key, value))
    }
    return result
}

/** When two entries map to one key the later one wins (the order of a Go map is random, so which one is later is not defined). */
public inline fun <K, V, R> Map<K, V>.mapKeys(transform: (Map.Entry<K, V>) -> R): Map<R, V> {
    val result = mutableMapOf<R, V>()
    for ((key, value) in this) {
        result[transform(mapEntry(key, value))] = value
    }
    return result
}

public inline fun <K, V> Map<K, V>.filterKeys(predicate: (K) -> Boolean): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for ((key, value) in this) {
        if (predicate(key)) {
            result[key] = value
        }
    }
    return result
}

/** The lambda takes the entry (`forEach { (k, v) -> }` destructures it, `forEach { e -> }` keeps it); the order is that of the Go map (D14). */
public inline fun <K, V> Map<K, V>.forEach(action: (Map.Entry<K, V>) -> Unit) {
    for ((key, value) in this) {
        action(mapEntry(key, value))
    }
}

/** `map + (k to v)`: a new map with the entry added (an existing key gets the new value). */
public inline operator fun <K, V> Map<K, V>.plus(pair: Pair<K, V>): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for ((key, value) in this) {
        result[key] = value
    }
    result[pair.first] = pair.second
    return result
}

/** `a + b`: a new map with the entries of both; the entries of [map] win on a shared key. */
public inline operator fun <K, V> Map<K, V>.plus(map: Map<K, V>): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for ((key, value) in this) {
        result[key] = value
    }
    for ((key, value) in map) {
        result[key] = value
    }
    return result
}

/** `map - key`: a new map without [key]. */
public inline operator fun <K, V> Map<K, V>.minus(key: K): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for ((k, value) in this) {
        if (k != key) {
            result[k] = value
        }
    }
    return result
}
