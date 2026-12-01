package kotlin.collections

// Map transforms (S2-04). `mapValues` and `Map.filter` take a `Map.Entry` lambda parameter, which has no value form until S2-08;
// only the operators that see keys or values alone are here. Like the List transforms, the result is a new map and the loops are inline.

public inline fun <reified K, reified V> Map<K, V>.filterKeys(predicate: (K) -> Boolean): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for ((key, value) in this) {
        if (predicate(key)) {
            result[key] = value
        }
    }
    return result
}
