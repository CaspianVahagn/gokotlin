@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.collections

import gokotlin.internal.GoIntrinsic

// Collection transforms (S2-04). Each operator is an ordinary Kotlin `inline` function over `List<T>` (a Go slice, ADR-0004): the
// backend inlines it, every stage is a plain Go loop and no lambda or function call remains. Results are new lists (copy semantics,
// also for `take` / `drop`). The type parameters are `reified` so that the locals keep their Go types (Q60, Q66).
// `zip`, `associate`, `partition` and `unzip` (S2-08) are at the end; `mapNotNull` / `filterNotNull` are at the end (S3-09); Set, array and Map.Entry
// receivers are not provided yet (see docs/dialect.md#transforms-s2-04).

/** Reserves room for [additional] more elements without changing the length (`slices.Grow`), so a loop of `add`s does not regrow. */
@GoIntrinsic("slices.Grow(\$0, \$1)", into = "\$0")
public fun <E> MutableList<E>.ensureCapacity(additional: Int)

/** A new list holding the elements of [list] followed by [element]; [list] itself is not changed (`append` writes past its length only). */
@GoIntrinsic("append(\$0, \$1)")
public fun <E> listWithAppended(list: List<E>, element: E): List<E>

/** `a > b` as a Go operator (`Int`, `Long`, `Double`, `String`, `Char`): no `compareTo` call is left in the loops (S2-04). */
@GoIntrinsic("\$0 > \$1")
public fun <K : Comparable<K>> orderedGreater(a: K, b: K): Boolean

/** `a < b` as a Go operator, see [orderedGreater]. */
@GoIntrinsic("\$0 < \$1")
public fun <K : Comparable<K>> orderedLess(a: K, b: K): Boolean

/** Sorted with Go's `slices.Sorted` over the values; the receiver is not changed. Elements must be a Go ordered type (numbers, `String`). */
@GoIntrinsic("slices.Sorted(slices.Values(\$0))")
public fun <T : Comparable<T>> List<T>.sorted(): List<T>

public inline fun <reified T> List<T>.forEach(action: (T) -> Unit) {
    for (element in this) {
        action(element)
    }
}

public inline fun <reified T> List<T>.forEachIndexed(action: (index: Int, T) -> Unit) {
    for (index in 0 until size) {
        action(index, this[index])
    }
}

public inline fun <reified T, reified R> List<T>.map(transform: (T) -> R): List<R> {
    val result = mutableListOf<R>()
    result.ensureCapacity(size)
    for (element in this) {
        result.add(transform(element))
    }
    return result
}

public inline fun <reified T, reified R> List<T>.mapIndexed(transform: (index: Int, T) -> R): List<R> {
    val result = mutableListOf<R>()
    result.ensureCapacity(size)
    for (index in 0 until size) {
        result.add(transform(index, this[index]))
    }
    return result
}

public inline fun <reified T> List<T>.filter(predicate: (T) -> Boolean): List<T> {
    val result = mutableListOf<T>()
    for (element in this) {
        if (predicate(element)) {
            result.add(element)
        }
    }
    return result
}

public inline fun <reified T> List<T>.filterNot(predicate: (T) -> Boolean): List<T> {
    val result = mutableListOf<T>()
    for (element in this) {
        if (!predicate(element)) {
            result.add(element)
        }
    }
    return result
}

/** `transform` returns a `List` (Kotlin: `Iterable`); the results are concatenated in order. */
public inline fun <reified T, reified R> List<T>.flatMap(transform: (T) -> List<R>): List<R> {
    val result = mutableListOf<R>()
    for (element in this) {
        for (inner in transform(element)) {
            result.add(inner)
        }
    }
    return result
}

public inline fun <reified E> List<List<E>>.flatten(): List<E> {
    val result = mutableListOf<E>()
    for (inner in this) {
        for (element in inner) {
            result.add(element)
        }
    }
    return result
}

/** Groups keep the order of their first and later elements; the keys of the map are in Go's random map order (D14). */
public inline fun <reified T, reified K> List<T>.groupBy(keySelector: (T) -> K): Map<K, List<T>> {
    val groups = mutableMapOf<K, List<T>>()
    for (element in this) {
        val key = keySelector(element)
        groups[key] = listWithAppended(groups.getValue(key), element)
    }
    return groups
}

/** The last element of each key wins, as in Kotlin. */
public inline fun <reified T, reified K> List<T>.associateBy(keySelector: (T) -> K): Map<K, T> {
    val result = mutableMapOf<K, T>()
    for (element in this) {
        result[keySelector(element)] = element
    }
    return result
}

/** The last element of each key wins, as in Kotlin. */
public inline fun <reified T, reified V> List<T>.associateWith(valueSelector: (T) -> V): Map<T, V> {
    val result = mutableMapOf<T, V>()
    for (element in this) {
        result[element] = valueSelector(element)
    }
    return result
}

public inline fun <reified T> List<T>.distinct(): List<T> {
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

/**
 * Stable insertion sort of the indices by key: the elements with equal keys keep their order. O(n²) moves in the worst case
 * (a closure-free stable sort without a comparator closure; `slices.SortStableFunc` would need one).
 */
public inline fun <reified T, reified K : Comparable<K>> List<T>.sortedBy(selector: (T) -> K): List<T> {
    val keys = mutableListOf<K>()
    keys.ensureCapacity(size)
    for (element in this) {
        keys.add(selector(element))
    }
    val order = IntArray(size)
    for (i in 0 until size) {
        var j = i
        while (j > 0 && orderedGreater(keys[order[j - 1]], keys[i])) {
            order[j] = order[j - 1]
            j--
        }
        order[j] = i
    }
    val result = mutableListOf<T>()
    result.ensureCapacity(size)
    for (i in 0 until size) {
        result.add(this[order[i]])
    }
    return result
}

/** As [sortedBy], with the elements of larger keys first; equal keys keep their order. */
public inline fun <reified T, reified K : Comparable<K>> List<T>.sortedByDescending(selector: (T) -> K): List<T> {
    val keys = mutableListOf<K>()
    keys.ensureCapacity(size)
    for (element in this) {
        keys.add(selector(element))
    }
    val order = IntArray(size)
    for (i in 0 until size) {
        var j = i
        while (j > 0 && orderedLess(keys[order[j - 1]], keys[i])) {
            order[j] = order[j - 1]
            j--
        }
        order[j] = i
    }
    val result = mutableListOf<T>()
    result.ensureCapacity(size)
    for (i in 0 until size) {
        result.add(this[order[i]])
    }
    return result
}

public inline fun <reified T> List<T>.reversed(): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(size)
    for (i in 0 until size) {
        result.add(this[size - 1 - i])
    }
    return result
}

/** A negative [n] gives an empty list (Kotlin throws IllegalArgumentException; S2-09 / S4). */
public inline fun <reified T> List<T>.take(n: Int): List<T> {
    val end = if (n < 0) 0 else if (n < size) n else size
    val result = mutableListOf<T>()
    result.ensureCapacity(end)
    for (i in 0 until end) {
        result.add(this[i])
    }
    return result
}

/** A negative [n] drops nothing (Kotlin throws IllegalArgumentException; S2-09 / S4). */
public inline fun <reified T> List<T>.drop(n: Int): List<T> {
    val start = if (n < 0) 0 else if (n < size) n else size
    val result = mutableListOf<T>()
    result.ensureCapacity(size - start)
    for (i in start until size) {
        result.add(this[i])
    }
    return result
}

/** `xs + element`: a new list; the element is appended after the elements of `xs`. */
public inline operator fun <reified T> List<T>.plus(element: T): List<T> {
    val result = mutableListOf<T>()
    result.ensureCapacity(size + 1)
    for (x in this) {
        result.add(x)
    }
    result.add(element)
    return result
}

/** `xs - element`: a new list without the first element equal to [element] (`slices.Index`). */
public inline operator fun <reified T> List<T>.minus(element: T): List<T> {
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

/** Consecutive chunks of [size] elements; the last chunk may be shorter. [size] must be positive (Kotlin throws; S2-09 / S4). */
public inline fun <reified T> List<T>.chunked(size: Int): List<List<T>> {
    val result = mutableListOf<List<T>>()
    var start = 0
    while (start < this.size) {
        val end = if (start + size < this.size) start + size else this.size
        result.add(copyRange(start, end))
        start = end
    }
    return result
}

/** Every window of [size] consecutive elements (step 1, no partial windows). [size] must be positive (Kotlin throws; S2-09 / S4). */
public inline fun <reified T> List<T>.windowed(size: Int): List<List<T>> {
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
public inline fun <reified T : Any> List<T?>.filterNotNull(): List<T> {
    val result = mutableListOf<T>()
    for (element in this) {
        if (element != null) {
            result.add(element!!)
        }
    }
    return result
}

/** The results of [transform] that are not `null`, in order. */
public inline fun <reified T, reified R : Any> List<T>.mapNotNull(transform: (T) -> R?): List<R> {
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
public inline fun <reified T, reified R> List<T>.zip(other: List<R>): List<Pair<T, R>> {
    val n = if (size < other.size) size else other.size
    val result = mutableListOf<Pair<T, R>>()
    result.ensureCapacity(n)
    for (i in 0 until n) {
        result.add(Pair(this[i], other[i]))
    }
    return result
}

public inline fun <reified T, reified R, reified V> List<T>.zip(other: List<R>, transform: (T, R) -> V): List<V> {
    val n = if (size < other.size) size else other.size
    val result = mutableListOf<V>()
    result.ensureCapacity(n)
    for (i in 0 until n) {
        result.add(transform(this[i], other[i]))
    }
    return result
}

/** The last pair of each key wins, as in Kotlin. */
public inline fun <reified T, reified K, reified V> List<T>.associate(transform: (T) -> Pair<K, V>): Map<K, V> {
    val result = mutableMapOf<K, V>()
    for (element in this) {
        val pair = transform(element)
        result[pair.first] = pair.second
    }
    return result
}

/** The elements for which [predicate] holds, and the others, each in order. */
public inline fun <reified T> List<T>.partition(predicate: (T) -> Boolean): Pair<List<T>, List<T>> {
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

public inline fun <reified A, reified B> List<Pair<A, B>>.unzip(): Pair<List<A>, List<B>> {
    val firsts = mutableListOf<A>()
    val seconds = mutableListOf<B>()
    for (pair in this) {
        firsts.add(pair.first)
        seconds.add(pair.second)
    }
    return Pair<List<A>, List<B>>(firsts, seconds)
}

/** The entries of a map as pairs; the order is that of Go's map (random). */
public inline fun <reified K, reified V> Map<K, V>.toList(): List<Pair<K, V>> {
    val result = mutableListOf<Pair<K, V>>()
    for ((key, value) in this) {
        result.add(Pair(key, value))
    }
    return result
}
