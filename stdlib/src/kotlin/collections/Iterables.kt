package kotlin.collections

// The everyday calls on an `Iterable<T>` receiver (P-214): an `Iterable` value (the Go interface `rt.Iterable[T]`, ADR-0021), a class of the program that
// implements `Iterable`, `Map.values` (a `Collection`, a Go slice) and a range written at the call. Kotlin resolves a call on a `List`, a `Set` or a range with
// an overload of its own to that one (the more specific receiver), so these only serve the other receivers. Each one is an inline `for` loop over the
// receiver (ForLoopsLowering): `Iterator()` / `HasNext()` / `Next()` over an `rt.Iterable` or a class (also a `Collection` call result, which the receiver
// temporary of the inliner wraps in `rt.SliceIterable`), `range` over a `Collection` variable, a `for` clause over a range; neither the size nor an index of
// the receiver is read. Results are new, non-nil lists (ADR-0019). The messages of the failures are those of Kotlin's `Iterable` overloads.

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.sumOf(selector: (T) -> Int): Int {
    var total = 0
    for (element in this) {
        total += selector(element)
    }
    return total
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.sumOf(selector: (T) -> Long): Long {
    var total = 0L
    for (element in this) {
        total += selector(element)
    }
    return total
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Iterable<T>.sumOf(selector: (T) -> Double): Double {
    var total = 0.0
    for (element in this) {
        total += selector(element)
    }
    return total
}

public inline fun <T> Iterable<T>.count(): Int {
    var total = 0
    for (element in this) {
        total += 1
    }
    return total
}

public inline fun <T> Iterable<T>.count(predicate: (T) -> Boolean): Int {
    var total = 0
    for (element in this) {
        if (predicate(element)) {
            total += 1
        }
    }
    return total
}

// The early exits are a `break` out of the loop, as in the `List` overloads (Aggregates.kt): a `return` from inside the loop would need a wrapper loop in Go.

/** True when there is an element; only the first one is asked for. */
public inline fun <T> Iterable<T>.any(): Boolean {
    var found = false
    for (element in this) {
        found = true
        break
    }
    return found
}

public inline fun <T> Iterable<T>.any(predicate: (T) -> Boolean): Boolean {
    var found = false
    for (element in this) {
        if (predicate(element)) {
            found = true
            break
        }
    }
    return found
}

public inline fun <T> Iterable<T>.none(): Boolean {
    var found = false
    for (element in this) {
        found = true
        break
    }
    return !found
}

public inline fun <T> Iterable<T>.none(predicate: (T) -> Boolean): Boolean {
    var found = false
    for (element in this) {
        if (predicate(element)) {
            found = true
            break
        }
    }
    return !found
}

public inline fun <T> Iterable<T>.all(predicate: (T) -> Boolean): Boolean {
    var holds = true
    for (element in this) {
        if (!predicate(element)) {
            holds = false
            break
        }
    }
    return holds
}

/** Fails when there is no element (Kotlin: `NoSuchElementException`). */
public inline fun <T> Iterable<T>.first(): T {
    for (element in this) {
        return element
    }
    panicEmptyCollection("Collection is empty.")
}

/** The first element for which [predicate] holds; the scan stops there. Fails when there is none. */
public inline fun <T> Iterable<T>.first(predicate: (T) -> Boolean): T {
    for (element in this) {
        if (predicate(element)) {
            return element
        }
    }
    panicEmptyCollection("Collection contains no element matching the predicate.")
}

public inline fun <T> Iterable<T>.forEach(action: (T) -> Unit) {
    for (element in this) {
        action(element)
    }
}

public inline fun <T, R> Iterable<T>.map(transform: (T) -> R): List<R> {
    val result = mutableListOf<R>()
    for (element in this) {
        result.add(transform(element))
    }
    return result
}

public inline fun <T> Iterable<T>.filter(predicate: (T) -> Boolean): List<T> {
    val result = mutableListOf<T>()
    for (element in this) {
        if (predicate(element)) {
            result.add(element)
        }
    }
    return result
}

/** The elements as a new list, in the order of the iteration. */
public inline fun <T> Iterable<T>.toList(): List<T> {
    val result = mutableListOf<T>()
    for (element in this) {
        result.add(element)
    }
    return result
}

/** The distinct elements as a new set. */
public inline fun <T> Iterable<T>.toSet(): Set<T> {
    val result = mutableSetOf<T>()
    for (element in this) {
        result.add(element)
    }
    return result
}

public inline fun <T> Iterable<T>.joinToString(separator: String = ", ", prefix: String = "", postfix: String = ""): String {
    val joined = StringBuilder()
    if (prefix != "") {
        joined.append(prefix)
    }
    var first = true
    for (element in this) {
        if (!first) {
            joined.append(separator)
        }
        first = false
        joined.append("${element}")
    }
    if (postfix != "") {
        joined.append(postfix)
    }
    return joined.toString()
}

public inline fun <T> Iterable<T>.joinToString(
    separator: String = ", ",
    prefix: String = "",
    postfix: String = "",
    transform: (T) -> String,
): String {
    val joined = StringBuilder()
    if (prefix != "") {
        joined.append(prefix)
    }
    var first = true
    for (element in this) {
        if (!first) {
            joined.append(separator)
        }
        first = false
        joined.append(transform(element))
    }
    if (postfix != "") {
        joined.append(postfix)
    }
    return joined.toString()
}
