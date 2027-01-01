@file:Suppress("UNINITIALIZED_VARIABLE")

package kotlin.collections

// P-652: the order and equality questions of `Iterable`, Kotlin 2.4. Those of arrays are in collections/ArraySorting.kt.

/** True when no element is larger than the one after it (`compareTo`), and for fewer than two elements. */
public inline fun <T : Comparable<T>> Iterable<T>.isSorted(): Boolean {
    var first = true
    var previous: T
    for (element in this) {
        if (!first && compareValues(previous, element) > 0) return false
        previous = element
        first = false
    }
    return true
}

/** True when no element is smaller than the one after it. */
public inline fun <T : Comparable<T>> Iterable<T>.isSortedDescending(): Boolean {
    var first = true
    var previous: T
    for (element in this) {
        if (!first && compareValues(previous, element) < 0) return false
        previous = element
        first = false
    }
    return true
}

/** As [isSorted], in the order of [comparator]. */
public inline fun <T> Iterable<T>.isSortedWith(comparator: Comparator<in T>): Boolean {
    var first = true
    var previous: T
    for (element in this) {
        if (!first && comparator.compare(previous, element) > 0) return false
        previous = element
        first = false
    }
    return true
}

/** As [isSorted] for the keys of [selector]; null is the smallest key. The selector is not called for fewer than two elements. */
public inline fun <T, R : Comparable<R>> Iterable<T>.isSortedBy(selector: (T) -> R?): Boolean {
    var count = 0
    var head: T
    var previous: R? = null
    for (element in this) {
        if (count == 0) {
            head = element
        } else {
            if (count == 1) previous = selector(head)
            val current = selector(element)
            if (compareValues(previous, current) > 0) return false
            previous = current
        }
        count++
    }
    return true
}

/** As [isSortedDescending] for the keys of [selector]. */
public inline fun <T, R : Comparable<R>> Iterable<T>.isSortedByDescending(selector: (T) -> R?): Boolean {
    var count = 0
    var head: T
    var previous: R? = null
    for (element in this) {
        if (count == 0) {
            head = element
        } else {
            if (count == 1) previous = selector(head)
            val current = selector(element)
            if (compareValues(previous, current) < 0) return false
            previous = current
        }
        count++
    }
    return true
}

/** True when every element equals the first one, and for no element. */
@ExperimentalStdlibApi
public inline fun <T> Iterable<T>.allEqual(): Boolean {
    var first = true
    var head: T
    for (element in this) {
        if (first) {
            head = element
            first = false
        } else if (head != element) return false
    }
    return true
}

/** As [allEqual] for the keys of [selector], which is not called for fewer than two elements. */
@ExperimentalStdlibApi
public inline fun <T, K> Iterable<T>.allEqualBy(selector: (T) -> K): Boolean {
    var count = 0
    var head: T
    var key: K
    for (element in this) {
        if (count == 0) {
            head = element
        } else {
            if (count == 1) key = selector(head)
            if (selector(element) != key) return false
        }
        count++
    }
    return true
}

/** [allEqual] of `Double`s, which Kotlin compares by `equals` (NaN equals NaN, -0.0 is not 0.0): not the `==` of Go. */
@ExperimentalStdlibApi
public inline fun Iterable<Double>.allEqual(): Boolean {
    var first = true
    var head = 0.0
    for (element in this) {
        if (first) {
            head = element
            first = false
        } else if (head.compareTo(element) != 0) return false
    }
    return true
}

/** [allEqual] of `Float`s, which Kotlin compares by `equals` (NaN equals NaN, -0.0 is not 0.0): not the `==` of Go. */
@ExperimentalStdlibApi
public inline fun Iterable<Float>.allEqual(): Boolean {
    var first = true
    var head = 0.0f
    for (element in this) {
        if (first) {
            head = element
            first = false
        } else if (head.compareTo(element) != 0) return false
    }
    return true
}

/** P-860: without elements, as `sorted()` of a `List<Nothing>`; the source is asked as before. */
public inline fun Iterable<Nothing>.allEqual(): Boolean = none()

/** True when no two elements are equal (P-872). As in Kotlin a single element is not asked for its `hashCode`. */
@ExperimentalStdlibApi
public inline fun <T> Iterable<T>.allDistinct(): Boolean = allDistinctBy { it }

/** As [allDistinct] for the keys of [selector], which is not called for a single element, nor after the first key that was there before. */
@ExperimentalStdlibApi
public inline fun <T, K> Iterable<T>.allDistinctBy(selector: (T) -> K): Boolean {
    val seen = mutableSetOf<K>()
    var count = 0
    var head: T
    for (element in this) {
        if (count == 0) {
            head = element
        } else {
            if (count == 1) seen.add(selector(head))
            seen.add(selector(element))
            if (seen.size == count) return false // the set did not grow
        }
        count++
    }
    return true
}
