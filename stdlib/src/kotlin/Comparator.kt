package kotlin

/**
 * Orders two values (P-114, Q468): negative when the first comes first, zero when they are equal, positive when the second comes first. A comparator is the function value itself:
 * `Comparator<String> { a, b -> ... }` and a plain lambda `{ a, b -> ... }` both work where one is expected.
 */
public typealias Comparator<T> = (T, T) -> Int

public inline fun <T> Comparator(crossinline compare: (T, T) -> Int): Comparator<T> = { a, b -> compare(a, b) }

/** The order of the values of [selector]: `list.sortedWith(compareBy { it.length })`. */
public inline fun <T, K : Comparable<K>> compareBy(crossinline selector: (T) -> K): Comparator<T> = { a, b ->
    val x = selector(a)
    val y = selector(b)
    if (x < y) -1 else if (x > y) 1 else 0
}

/** As [compareBy], the larger values first. */
public inline fun <T, K : Comparable<K>> compareByDescending(crossinline selector: (T) -> K): Comparator<T> = { a, b ->
    val x = selector(a)
    val y = selector(b)
    if (x > y) -1 else if (x < y) 1 else 0
}
