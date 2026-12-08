@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin

import gokotlin.internal.GoIntrinsic

/**
 * Orders two values (P-114, Q468, P-129): negative when the first comes first, zero when they are equal, positive when the second comes first.
 * A `fun interface`: `Comparator<String> { a, b -> ... }` and a plain lambda `{ a, b -> ... }` both work where one is expected, and a class or a
 * `companion object` can implement it (`companion object : Comparator<Item> { override fun compare(a: Item, b: Item) = ... }`).
 */
public fun interface Comparator<T> {
    public fun compare(a: T, b: T): Int
}

/**
 * The order of two values of any `Comparable` type: numbers, `String`, `Char`, `Boolean`, enums and classes with `compareTo` (`rt.CompareValues`); `null` is the least
 * (Kotlin's `compareValues`). The key selectors of [compareBy] and [thenBy] return a `Comparable<*>?` as Kotlin's own, so `compareBy<Item> { it.size }` has one type argument.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CompareValues(\$0, \$1)")
public fun compareValues(a: Comparable<*>?, b: Comparable<*>?): Int

/** The order of the values of [selector]: `list.sortedWith(compareBy { it.length })`. */
public inline fun <T> compareBy(crossinline selector: (T) -> Comparable<*>?): Comparator<T> = Comparator { a, b -> compareValues(selector(a), selector(b)) }

/** As [compareBy], the larger values first. */
public inline fun <T> compareByDescending(crossinline selector: (T) -> Comparable<*>?): Comparator<T> = Comparator { a, b -> compareValues(selector(b), selector(a)) }

/** This order, and for the values it calls equal the order of [selector]. */
public inline fun <T> Comparator<T>.thenBy(crossinline selector: (T) -> Comparable<*>?): Comparator<T> {
    val first = this
    return Comparator { a, b ->
        val c = first.compare(a, b)
        if (c != 0) c else compareValues(selector(a), selector(b))
    }
}

/** As [thenBy], the larger values first. */
public inline fun <T> Comparator<T>.thenByDescending(crossinline selector: (T) -> Comparable<*>?): Comparator<T> {
    val first = this
    return Comparator { a, b ->
        val c = first.compare(a, b)
        if (c != 0) c else compareValues(selector(b), selector(a))
    }
}

/** This order, and for the values it calls equal the order of [other]. */
public inline fun <T> Comparator<T>.then(other: Comparator<T>): Comparator<T> {
    val first = this
    return Comparator { a, b ->
        val c = first.compare(a, b)
        if (c != 0) c else other.compare(a, b)
    }
}

/** The opposite order. */
public inline fun <T> Comparator<T>.reversed(): Comparator<T> {
    val first = this
    return Comparator { a, b -> first.compare(b, a) }
}
