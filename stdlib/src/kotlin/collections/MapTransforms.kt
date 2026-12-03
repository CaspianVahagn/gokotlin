@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.collections

import gokotlin.internal.GoIntrinsic

// Map transforms (S2-04, S2-08). The lambda of `mapValues`, `mapKeys` and `Map.filter` takes a `Map.Entry`, the Go struct value `rt.Entry[K, V]`
// that the loop makes for each pair (no allocation). Like the List transforms, the result is a new map and the loops are inline.
// The order of the entries of a Go map is random (D14).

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
