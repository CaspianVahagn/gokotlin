@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.collections

import gokotlin.internal.GoIntrinsic

// P-610: in-place sorting and the order / equality questions of arrays. The sorts are those of a MutableList (MutableCollections.kt), on the slice of an array. They take an
// `Array<T>`, not an `Array<out T>`: an array of a subtype is another Go slice type, its conversion would be a copy and sorting the copy would change nothing.

/** Sorts the array in place, stably (`slices.SortStableFunc`). Stdlib-internal. */
@GoIntrinsic("slices.SortStableFunc(\$0, \$1)", statement = true)
public fun <T> Array<T>.sortStableInPlace(comparator: (T, T) -> Int)

/** Sorts the array in place by [comparator], stably. */
@GoIntrinsic("slices.SortStableFunc(\$0, \$1.Compare)", statement = true)
public fun <T> Array<T>.sortWith(comparator: Comparator<in T>)

/** A copy of the array, sorted by [comparator]. */
public inline fun <T> Array<T>.sortedArrayWith(comparator: Comparator<in T>): Array<T> {
    val result = copyOf()
    result.sortWith(comparator)
    return result
}

/** As [sortBy] for a `Double` key: NaN is the largest key (P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> Array<T>.sortBy(crossinline selector: (T) -> Double) {
    sortStableInPlace { a, b -> selector(a).compareTo(selector(b)) }
}

/** As [sortByDescending] for a `Double` key: NaN is the largest key (P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> Array<T>.sortByDescending(crossinline selector: (T) -> Double) {
    sortStableInPlace { a, b -> selector(b).compareTo(selector(a)) }
}

/** As [sortBy] for a `Float` key: NaN is the largest key (P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> Array<T>.sortBy(crossinline selector: (T) -> Float) {
    sortStableInPlace { a, b -> selector(a).compareTo(selector(b)) }
}

/** As [sortByDescending] for a `Float` key: NaN is the largest key (P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> Array<T>.sortByDescending(crossinline selector: (T) -> Float) {
    sortStableInPlace { a, b -> selector(b).compareTo(selector(a)) }
}

/** Sorts the list in place by the value of [selector], smallest first; stable (equal keys keep their order). */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Array<T>.sortBy(crossinline selector: (T) -> K) {
    sortStableInPlace { a, b ->
        val x = selector(a)
        val y = selector(b)
        if (x < y) -1 else if (x > y) 1 else 0
    }
}

/** As [sortBy], with the elements of larger keys first; equal keys keep their order. */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Array<T>.sortByDescending(crossinline selector: (T) -> K) {
    sortStableInPlace { a, b ->
        val x = selector(a)
        val y = selector(b)
        if (x > y) -1 else if (x < y) 1 else 0
    }
}

/** As [sortBy] for a key that may be null (P-502): null is the smallest key. */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Array<T>.sortBy(crossinline selector: (T) -> K?) {
    sortStableInPlace { a, b -> compareValues(selector(a), selector(b)) }
}

/** As [sortByDescending] for a key that may be null (P-502): null is the smallest key. */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Array<T>.sortByDescending(crossinline selector: (T) -> K?) {
    sortStableInPlace { a, b -> compareValues(selector(b), selector(a)) }
}

/** True when no element is larger than the one after it (`compareTo`), and for fewer than two elements. */
public inline fun <T : Comparable<T>> ArraySource<T>.isSorted(): Boolean {
    val list = asList()
    for (i in 1..<list.size) if (compareValues(list[i - 1], list[i]) > 0) return false
    return true
}

/** True when no element is smaller than the one after it. */
public inline fun <T : Comparable<T>> ArraySource<T>.isSortedDescending(): Boolean {
    val list = asList()
    for (i in 1..<list.size) if (compareValues(list[i - 1], list[i]) < 0) return false
    return true
}

/** As [isSorted], in the order of [comparator]. */
public inline fun <T> ArraySource<T>.isSortedWith(comparator: Comparator<in T>): Boolean {
    val list = asList()
    for (i in 1..<list.size) if (comparator.compare(list[i - 1], list[i]) > 0) return false
    return true
}

/** As [isSorted] for the keys of [selector]; null is the smallest key. The selector is not called for fewer than two elements. */
public inline fun <T, R : Comparable<R>> ArraySource<T>.isSortedBy(selector: (T) -> R?): Boolean {
    val list = asList()
    if (list.size < 2) return true
    var previous = selector(list[0])
    for (i in 1..<list.size) {
        val current = selector(list[i])
        if (compareValues(previous, current) > 0) return false
        previous = current
    }
    return true
}

/** As [isSortedDescending] for the keys of [selector]. */
public inline fun <T, R : Comparable<R>> ArraySource<T>.isSortedByDescending(selector: (T) -> R?): Boolean {
    val list = asList()
    if (list.size < 2) return true
    var previous = selector(list[0])
    for (i in 1..<list.size) {
        val current = selector(list[i])
        if (compareValues(previous, current) < 0) return false
        previous = current
    }
    return true
}

/** True when every element equals the first one, and for an empty array. */
@ExperimentalStdlibApi
public inline fun <T> ArraySource<T>.allEqual(): Boolean {
    val list = asList()
    for (i in 1..<list.size) if (list[0] != list[i]) return false
    return true
}

/** As [allEqual] for the keys of [selector]. */
@ExperimentalStdlibApi
public inline fun <T, K> ArraySource<T>.allEqualBy(selector: (T) -> K): Boolean {
    val list = asList()
    if (list.size < 2) return true
    val first = selector(list[0])
    for (i in 1..<list.size) if (selector(list[i]) != first) return false
    return true
}

/** True when no two elements are equal (P-872). */
@ExperimentalStdlibApi
public inline fun <T> ArraySource<T>.allDistinct(): Boolean = allDistinctBy { it }

/** As [allDistinct] for the keys of [selector], which is not called after the first key that was there before. */
@ExperimentalStdlibApi
public inline fun <T, K> ArraySource<T>.allDistinctBy(selector: (T) -> K): Boolean {
    val list = asList()
    if (list.size < 2) return true
    val seen = mutableSetOf<K>()
    for (i in list.indices) {
        seen.add(selector(list[i]))
        if (seen.size == i) return false // the set did not grow
    }
    return true
}

/** The hash code of the list of the elements, as `java.util.Arrays.hashCode`. */
public inline fun <T> ArraySource<T>.contentHashCode(): Int = asList().hashCode()

/** As [allEqual], by `compareTo` as in Kotlin: NaN equals NaN, -0.0 is not 0.0. */
@ExperimentalStdlibApi
public inline fun DoubleArray.allEqual(): Boolean {
    for (i in 1..<size) if (this[0].compareTo(this[i]) != 0) return false
    return true
}

/** As [allEqual] of a `DoubleArray`. */
@ExperimentalStdlibApi
public inline fun FloatArray.allEqual(): Boolean {
    for (i in 1..<size) if (this[0].compareTo(this[i]) != 0) return false
    return true
}

/** 0 for null (P-672). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.HashCodeNull(\$0)")
public fun <T> ArraySource<T>?.contentHashCode(): Int
