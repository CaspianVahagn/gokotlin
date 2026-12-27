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

/** The order of [a] and [b] by the value of [selector], null first: -1, 0 or 1 (P-665). */
public inline fun <T> compareValuesBy(a: T, b: T, selector: (T) -> Comparable<*>?): Int = compareValues(selector(a), selector(b))

/** As [compareValuesBy], the first selector whose values differ decides. */
public inline fun <T> compareValuesBy(a: T, b: T, first: (T) -> Comparable<*>?, second: (T) -> Comparable<*>?): Int {
    val c = compareValues(first(a), first(b))
    return if (c != 0) c else compareValues(second(a), second(b))
}

public inline fun <T> compareValuesBy(a: T, b: T, first: (T) -> Comparable<*>?, second: (T) -> Comparable<*>?, third: (T) -> Comparable<*>?): Int {
    var c = compareValues(first(a), first(b))
    if (c == 0) c = compareValues(second(a), second(b))
    return if (c != 0) c else compareValues(third(a), third(b))
}

public inline fun <T> compareValuesBy(a: T, b: T, vararg selectors: (T) -> Comparable<*>?): Int {
    require(selectors.size > 0)
    for (selector in selectors) {
        val c = compareValues(selector(a), selector(b))
        if (c != 0) return c
    }
    return 0
}

/** The order of the values of [selector] by [comparator]. */
public inline fun <T, K> compareValuesBy(a: T, b: T, comparator: Comparator<in K>, selector: (T) -> K): Int = comparator.compare(selector(a), selector(b))

/** The natural order (P-502): `list.sortedWith(naturalOrder())`. */
public inline fun <T : Comparable<T>> naturalOrder(): Comparator<T> = Comparator { a, b -> compareValues(a, b) }

/** The opposite of the natural order (P-502). */
public inline fun <T : Comparable<T>> reverseOrder(): Comparator<T> = Comparator { a, b -> compareValues(b, a) }

/** The order of [comparator] with null before every value (P-502). */
public inline fun <T : Any> nullsFirst(comparator: Comparator<T>): Comparator<T?> = Comparator { a, b ->
    if (a == null) {
        if (b == null) 0 else -1
    } else if (b == null) {
        1
    } else {
        comparator.compare(a, b)
    }
}

/** The natural order with null before every value. */
public inline fun <T : Comparable<T>> nullsFirst(): Comparator<T?> = nullsFirst(naturalOrder<T>())

/** The order of [comparator] with null after every value (P-502). */
public inline fun <T : Any> nullsLast(comparator: Comparator<T>): Comparator<T?> = Comparator { a, b ->
    if (a == null) {
        if (b == null) 0 else 1
    } else if (b == null) {
        -1
    } else {
        comparator.compare(a, b)
    }
}

/** The natural order with null after every value. */
public inline fun <T : Comparable<T>> nullsLast(): Comparator<T?> = nullsLast(naturalOrder<T>())

/** The order of the values of [first], then of [second] for the values it calls equal (P-502). */
public inline fun <T> compareBy(crossinline first: (T) -> Comparable<*>?, crossinline second: (T) -> Comparable<*>?): Comparator<T> = Comparator { a, b ->
    val c = compareValues(first(a), first(b))
    if (c != 0) c else compareValues(second(a), second(b))
}

/** As [compareBy] of two selectors, with a third one. */
public inline fun <T> compareBy(
    crossinline first: (T) -> Comparable<*>?,
    crossinline second: (T) -> Comparable<*>?,
    crossinline third: (T) -> Comparable<*>?,
): Comparator<T> = Comparator { a, b ->
    var c = compareValues(first(a), first(b))
    if (c == 0) c = compareValues(second(a), second(b))
    if (c != 0) c else compareValues(third(a), third(b))
}

/** The order of the values of the [selectors], each for the values the ones before call equal (P-502): the keys of four or more are compared at run time, boxed. */
public inline fun <T> compareBy(vararg selectors: (T) -> Comparable<*>?): Comparator<T> = Comparator { a, b ->
    var c = 0
    var i = 0
    while (c == 0 && i < selectors.size) {
        val selector = selectors[i]
        c = compareValues(selector(a), selector(b))
        i++
    }
    c
}

/** The order of the values of [selector]: `list.sortedWith(compareBy { it.length })`. */
public inline fun <T> compareBy(crossinline selector: (T) -> Comparable<*>?): Comparator<T> = Comparator { a, b -> compareValues(selector(a), selector(b)) }

/** As [compareBy], the larger values first. */
public inline fun <T> compareByDescending(crossinline selector: (T) -> Comparable<*>?): Comparator<T> = Comparator { a, b -> compareValues(selector(b), selector(a)) }

/** The order of the values of [selector] by [comparator]: `compareBy<Item, String>(String.CASE_INSENSITIVE_ORDER) { it.name }` (P-530). */
public inline fun <T, K> compareBy(comparator: Comparator<in K>, crossinline selector: (T) -> K): Comparator<T> = Comparator { a, b -> comparator.compare(selector(a), selector(b)) }

/** As [compareBy] of a comparator, the opposite order. */
public inline fun <T, K> compareByDescending(comparator: Comparator<in K>, crossinline selector: (T) -> K): Comparator<T> = Comparator { a, b -> comparator.compare(selector(b), selector(a)) }

/** This order, and for the values it calls equal the order of [selector] by [comparator] (P-530). */
public inline fun <T, K> Comparator<T>.thenBy(comparator: Comparator<in K>, crossinline selector: (T) -> K): Comparator<T> {
    val first = this
    return Comparator { a, b ->
        val c = first.compare(a, b)
        if (c != 0) c else comparator.compare(selector(a), selector(b))
    }
}

/** As [thenBy] of a comparator, the opposite order for [selector]. */
public inline fun <T, K> Comparator<T>.thenByDescending(comparator: Comparator<in K>, crossinline selector: (T) -> K): Comparator<T> {
    val first = this
    return Comparator { a, b ->
        val c = first.compare(a, b)
        if (c != 0) c else comparator.compare(selector(b), selector(a))
    }
}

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
public inline infix fun <T> Comparator<T>.then(other: Comparator<in T>): Comparator<T> {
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

/** This order, and for the values it calls equal the opposite order of [other] (P-502). */
public inline infix fun <T> Comparator<T>.thenDescending(other: Comparator<in T>): Comparator<T> {
    val first = this
    return Comparator { a, b ->
        val c = first.compare(a, b)
        if (c != 0) c else other.compare(b, a)
    }
}
