@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED", "UNINITIALIZED_VARIABLE")

package kotlin.sequences

import gokotlin.internal.AsksArgument
import gokotlin.internal.GoIntrinsic
import gokotlin.internal.seq
import kotlin.collections.*
import kotlin.coroutines.RestrictsSuspension

// P-06 (ADR-0023): `Sequence<T>` is Go's `iter.Seq[T]`, a function that is handed `yield`. Every operator returns a new such function and runs nothing,
// the terminal operations and `for (x in seq)` (`for x := range seq`) pull the elements through the whole chain one at a time, so the interleaving of
// side effects (`onEach { println(it) }`) and the early end of an infinite sequence are Kotlin's.
// Where an operator does not look at what an element is, it is a generic function of rt/seq.go (`rt.SeqMap(xs, f)`); where Kotlin semantics of the element
// matter (equality for `distinct`, nullable results of `mapNotNull`, `firstOrNull`) it is an inline function over the `seq { yield -> ... }` primitive and
// plain Go loops, like the collection operators. `sequence { yield(x) }` is the function literal itself (P-505); `iterator { }` is not provided.

/** Only a Go `iter.Seq` stands behind it: a class of the program cannot implement it. Used by `for (x in seq)`. */
public class Sequence<out T> private constructor() {
    public operator fun iterator(): Iterator<T>
}

// ------------------------------------------------------------ sources

/** `emptySequence<T>()`. */
public inline fun <T> emptySequence(): Sequence<T> = seq { _ -> }

/** The elements in order: Go's `slices.Values([]T{...})`. */
@GoIntrinsic("slices.Values([]\$T0{\$0})")
public fun <T> sequenceOf(vararg elements: T): Sequence<T>

/** A sequence is its own `asSequence()`. */
public inline fun <T> Sequence<T>.asSequence(): Sequence<T> = this

/** The elements of the list (a Go slice, read-only: its length is fixed when the sequence is made). */
@GoIntrinsic("slices.Values(\$0)")
public fun <T> List<T>.asSequence(): Sequence<T>

/** A `MutableList` is a pointer to the slice (ADR-0004): the sequence is a view that reads the list when it is iterated, so elements added later are seen, as in Kotlin. */
public inline fun <T> MutableList<T>.asSequence(): Sequence<T> = seq { `yield` ->
    // Go's `range` keeps the length at the start: a walk that appends to its own list ends (Kotlin throws `ConcurrentModificationException`)
    for (element in this) {
        if (!`yield`(element)) {
            return@seq
        }
    }
}

@GoIntrinsic("slices.Values(\$0)")
public fun <T> ArraySource<T>.asSequence(): Sequence<T>

/** A `Collection` is a Go slice (P-775). */
@GoIntrinsic("slices.Values(\$0)")
public fun <T> Collection<T>.asSequence(): Sequence<T>

/** The elements of the set, in Go's map order (D14); `sorted()` makes the order stable. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqOfSet(\$0)")
public fun <T> Set<T>.asSequence(): Sequence<T>

/** The elements of a set of data classes (P-873), which is a Go map of key structs, read from the set as the sequence is walked. Only the compiler calls it, for `sequence + set`. */
@PublishedApi
internal inline fun <T> SetLike<T>.setAsSequence(): Sequence<T> = seq { `yield` ->
    for (element in this) {
        if (!`yield`(element)) {
            return@seq
        }
    }
}

/** The entries of the map, in Go's map order. They are `Map.Entry` values, usable in lambdas (`entry.key`, `entry.value`), not as a value kept elsewhere. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqOfMap(\$0)")
public fun <K, V> Map<K, V>.asSequence(): Sequence<Map.Entry<K, V>>

/** A value that implements `Iterable` (a class of the program with `iterator()`). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqOfIterable(\$0)")
public fun <T> Iterable<T>.asSequence(): Sequence<T>

/** The elements the iterator has not handed out yet, read from it as the sequence is walked. Like Kotlin's, it can be iterated only once (`IllegalStateException` on the second iteration). */
public inline fun <T> Iterator<T>.asSequence(): Sequence<T> {
    var consumed = false
    return seq { `yield` ->
        if (consumed) {
            throw IllegalStateException("This sequence can be consumed only once.")
        }
        consumed = true
        while (hasNext()) {
            if (!`yield`(next())) {
                return@seq
            }
        }
    }
}

/** `(a..b).asSequence()`, `(a until b).asSequence()` of `Int` and `Long`: the backend makes it `rt.SeqRange(a, b)` (a range is no value, only these two shapes are read). */
public fun kotlin.ranges.IntRange.asSequence(): Sequence<Int>
public fun kotlin.ranges.LongRange.asSequence(): Sequence<Long>

/** `seed, f(seed), f(f(seed)), ...` up to the first `null`; each iteration of the sequence starts again from [seed]. A `null` seed is the empty sequence. */
public inline fun <T : Any> generateSequence(seed: T?, crossinline nextFunction: (T) -> T?): Sequence<T> = seq { `yield` ->
    var current = seed
    while (current != null) {
        if (!`yield`(current!!)) {
            return@seq
        }
        current = nextFunction(current!!)
    }
}

/** The values of [nextFunction] up to the first `null`. Like Kotlin's, it can be iterated only once (`IllegalStateException` on the second iteration). */
public inline fun <T : Any> generateSequence(crossinline nextFunction: () -> T?): Sequence<T> {
    var consumed = false
    return seq { `yield` ->
        if (consumed) {
            throw IllegalStateException("This sequence can be consumed only once.")
        }
        consumed = true
        while (true) {
            val next = nextFunction()
            if (next == null || !`yield`(next!!)) {
                return@seq
            }
        }
    }
}

/** The first value is [seedFunction]'s (called on each iteration), then each next one from the previous; it ends at the first `null`. */
public inline fun <T : Any> generateSequence(crossinline seedFunction: () -> T?, crossinline nextFunction: (T) -> T?): Sequence<T> = seq { `yield` ->
    var current = seedFunction()
    while (current != null) {
        if (!`yield`(current!!)) {
            return@seq
        }
        current = nextFunction(current!!)
    }
}

// ------------------------------------------------------------ lazy operators (rt/seq.go)

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqMap(\$0, \$1)")
public fun <T, R> Sequence<T>.map(transform: (T) -> R): Sequence<R>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqMapIndexed(\$0, \$1)")
public fun <T, R> Sequence<T>.mapIndexed(transform: (index: Int, T) -> R): Sequence<R>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqFilter(\$0, \$1)")
public fun <T> Sequence<T>.filter(predicate: (T) -> Boolean): Sequence<T>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqFilterNot(\$0, \$1)")
public fun <T> Sequence<T>.filterNot(predicate: (T) -> Boolean): Sequence<T>

/** [action] runs for each element as it passes through, before the next operator sees it. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqOnEach(\$0, \$1)")
public fun <T> Sequence<T>.onEach(action: (T) -> Unit): Sequence<T>

/** The source is not asked for an element after the [n]-th, so `take(3)` ends an infinite sequence. A negative [n] throws `IllegalArgumentException` at once. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqTake(\$0, \$1)")
public fun <T> Sequence<T>.take(n: Int): Sequence<T>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqDrop(\$0, \$1)")
public fun <T> Sequence<T>.drop(n: Int): Sequence<T>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqTakeWhile(\$0, \$1)")
public fun <T> Sequence<T>.takeWhile(predicate: (T) -> Boolean): Sequence<T>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqDropWhile(\$0, \$1)")
public fun <T> Sequence<T>.dropWhile(predicate: (T) -> Boolean): Sequence<T>

/** [transform] returns a `Sequence`; the overloads for a `List`, a `Set` and an `Iterable` are below. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqFlatMap(\$0, \$1)")
public fun <T, R> Sequence<T>.flatMap(transform: (T) -> Sequence<R>): Sequence<R>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqFlatten(\$0)")
public fun <T> Sequence<Sequence<T>>.flatten(): Sequence<T>

/** The pairs of the elements at the same position, until the shorter sequence ends. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqZip(\$0, \$1)")
public infix fun <T, R> Sequence<T>.zip(other: Sequence<R>): Sequence<Pair<T, R>>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqZipWith(\$0, \$1, \$2)")
public fun <T, R, V> Sequence<T>.zip(other: Sequence<R>, transform: (a: T, b: R) -> V): Sequence<V>

/** Lists of [size] elements, the last one possibly shorter. A [size] below 1 throws `IllegalArgumentException` at once. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqChunked(\$0, \$1)")
public fun <T> Sequence<T>.chunked(size: Int): Sequence<List<T>>

/** Each element with its index, as a Go struct value `rt.IndexedValue[T]` (P-496). The source of `for ((i, x) in seq.withIndex())` is [indexedPairs], which makes none. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqWithIndex(\$0)")
public fun <T> Sequence<T>.withIndex(): Sequence<IndexedValue<T>>

/** `withIndex()` as the source of a destructuring `for` loop: a Go `iter.Seq2` of index and element, not a `Sequence`. Only the compiler calls it (ForLoopsLowering). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqIndexed(\$0)")
internal fun <T> Sequence<T>.indexedPairs(): Sequence<IndexedValue<T>>

// The operators that look at the element itself are Kotlin over `seq { yield -> ... }`: equality (`distinct`), a nullable result (`mapNotNull`), the order of
// the elements (`sorted`, which collects the source when the sorted sequence is iterated, as Kotlin does).

public inline fun <T, R : Any> Sequence<T>.mapNotNull(crossinline transform: (T) -> R?): Sequence<R> = seq { `yield` ->
    for (element in this) {
        val mapped = transform(element)
        if (mapped != null && !`yield`(mapped!!)) {
            return@seq
        }
    }
}

public inline fun <T : Any> Sequence<T?>.filterNotNull(): Sequence<T> = seq { `yield` ->
    for (element in this) {
        if (element != null && !`yield`(element!!)) {
            return@seq
        }
    }
}

/** Each element once, in the order of its first occurrence; the elements seen so far are kept in a set while the sequence is iterated. */
public inline fun <T> Sequence<T>.distinct(): Sequence<T> = seq { `yield` ->
    val seen = mutableSetOf<T>()
    for (element in this) {
        if (!seen.contains(element)) {
            seen.add(element)
            if (!`yield`(element)) {
                return@seq
            }
        }
    }
}

public inline fun <T : Comparable<T>> Sequence<T>.sorted(): Sequence<T> = seq { `yield` ->
    for (element in this.toList().sorted()) {
        if (!`yield`(element)) {
            return@seq
        }
    }
}

public inline fun <T : Comparable<T>> Sequence<T>.sortedDescending(): Sequence<T> = seq { `yield` ->
    for (element in this.toList().sortedDescending()) {
        if (!`yield`(element)) {
            return@seq
        }
    }
}

/** Stable; the keys are ordered as Kotlin orders them (`rt.Compare`), the selector is called for each comparison. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqSortedBy(\$0, \$1)")
@OverloadResolutionByLambdaReturnType
public fun <T, K : Comparable<K>> Sequence<T>.sortedBy(selector: (T) -> K): Sequence<T>

@OverloadResolutionByLambdaReturnType
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqSortedBy(\$0, \$1)")
public fun <T> Sequence<T>.sortedBy(selector: (T) -> Double): Sequence<T>

@OverloadResolutionByLambdaReturnType
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqSortedBy(\$0, \$1)")
public fun <T> Sequence<T>.sortedBy(selector: (T) -> Float): Sequence<T>

/** The elements ordered by [comparator] (P-502), stably; the sequence is read and sorted on each iteration. */
public inline fun <T> Sequence<T>.sortedWith(comparator: Comparator<in T>): Sequence<T> = seq { `yield` ->
    val result = toList()
    result.sortStableInPlaceWith(comparator)
    for (element in result) {
        if (!`yield`(element)) {
            return@seq
        }
    }
}

/** As [sortedBy] for a key that may be null (P-502): null is the smallest key. The sequence is read and sorted on each iteration. */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Sequence<T>.sortedBy(crossinline selector: (T) -> K?): Sequence<T> = sortedWith(Comparator { a, b -> compareValues(selector(a), selector(b)) })

// ------------------------------------------------------------ terminal operations (plain Go loops, like the collection operators)

/** A new list; an empty sequence is an empty list. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqToList(\$0)")
public fun <T> Sequence<T>.toList(): List<T>

public inline fun <T> Sequence<T>.toMutableList(): MutableList<T> {
    val result = mutableListOf<T>()
    for (element in this) {
        result.add(element)
    }
    return result
}

public inline fun <T> Sequence<T>.toSet(): Set<T> {
    val result = mutableSetOf<T>()
    for (element in this) {
        result.add(element)
    }
    return result
}

public inline fun <T> Sequence<T>.forEach(action: (T) -> Unit) {
    for (element in this) {
        action(element)
    }
}

public inline fun <T> Sequence<T>.forEachIndexed(action: (index: Int, T) -> Unit) {
    var index = 0
    for (element in this) {
        action(index, element)
        index++
    }
}

public inline fun <T, R> Sequence<T>.fold(initial: R, operation: (acc: R, T) -> R): R {
    var accumulator = initial
    for (element in this) {
        accumulator = operation(accumulator, element)
    }
    return accumulator
}

/** Fails on an empty sequence (Kotlin: `UnsupportedOperationException`). */
public inline fun <S, T : S> Sequence<T>.reduce(operation: (acc: S, T) -> S): S {
    val all = this.toList()
    if (all.isEmpty()) {
        throw UnsupportedOperationException("Empty sequence can't be reduced.")
    }
    var accumulator: S = all[0]
    for (i in 1 until all.size) {
        accumulator = operation(accumulator, all[i])
    }
    return accumulator
}

public inline fun <T> Sequence<T>.count(): Int {
    var count = 0
    for (element in this) {
        count++
    }
    return count
}

public inline fun <T> Sequence<T>.count(predicate: (T) -> Boolean): Int {
    var count = 0
    for (element in this) {
        if (predicate(element)) {
            count++
        }
    }
    return count
}

public inline fun <T> Sequence<T>.any(): Boolean {
    for (element in this) {
        return true
    }
    return false
}

public inline fun <T> Sequence<T>.any(predicate: (T) -> Boolean): Boolean {
    for (element in this) {
        if (predicate(element)) {
            return true
        }
    }
    return false
}

public inline fun <T> Sequence<T>.none(): Boolean {
    for (element in this) {
        return false
    }
    return true
}

public inline fun <T> Sequence<T>.none(predicate: (T) -> Boolean): Boolean {
    for (element in this) {
        if (predicate(element)) {
            return false
        }
    }
    return true
}

public inline fun <T> Sequence<T>.all(predicate: (T) -> Boolean): Boolean {
    for (element in this) {
        if (!predicate(element)) {
            return false
        }
    }
    return true
}

@AsksArgument
public inline operator fun <T> Sequence<T>.contains(element: T): Boolean {
    for (candidate in this) {
        if (candidate == element) {
            return true
        }
    }
    return false
}

/** Fails on an empty sequence (`NoSuchElementException`). */
public inline fun <T> Sequence<T>.first(): T {
    for (element in this) {
        return element
    }
    panicEmptyCollection("Sequence is empty.")
}

public inline fun <T> Sequence<T>.first(predicate: (T) -> Boolean): T {
    for (element in this) {
        if (predicate(element)) {
            return element
        }
    }
    panicEmptyCollection("Sequence contains no element matching the predicate.")
}

public inline fun <T> Sequence<T>.firstOrNull(): T? {
    for (element in this) {
        return element
    }
    return null
}

public inline fun <T> Sequence<T>.firstOrNull(predicate: (T) -> Boolean): T? {
    for (element in this) {
        if (predicate(element)) {
            return element
        }
    }
    return null
}

public inline fun <T> Sequence<T>.find(predicate: (T) -> Boolean): T? {
    for (element in this) {
        if (predicate(element)) {
            return element
        }
    }
    return null
}

/** Fails on an empty sequence (`NoSuchElementException`); the whole sequence is read. */
public inline fun <T> Sequence<T>.last(): T {
    val all = this.toList()
    if (all.isEmpty()) {
        panicEmptyCollection("Sequence is empty.")
    }
    return all[all.size - 1]
}

public inline fun <T> Sequence<T>.lastOrNull(): T? {
    val all = this.toList()
    if (all.isEmpty()) {
        return null
    }
    return all[all.size - 1]
}

/** Fails with `IndexOutOfBoundsException` when the sequence has no element at [index]; the source is read up to it only. */
public inline fun <T> Sequence<T>.elementAt(index: Int): T {
    var position = 0
    for (element in this) {
        if (position == index) {
            return element
        }
        position++
    }
    throw IndexOutOfBoundsException("Sequence doesn't contain element at index $index.")
}

public inline fun <T> Sequence<T>.elementAtOrNull(index: Int): T? {
    var position = 0
    for (element in this) {
        if (position == index) {
            return element
        }
        position++
    }
    return null
}

/** Fails on an empty sequence (`NoSuchElementException`). */
public inline fun <T : Comparable<T>> Sequence<T>.max(): T = this.toList().max()

public inline fun <T : Comparable<T>> Sequence<T>.min(): T = this.toList().min()

public inline fun <T : Comparable<T>> Sequence<T>.maxOrNull(): T? = this.toList().maxOrNull()

public inline fun <T : Comparable<T>> Sequence<T>.minOrNull(): T? = this.toList().minOrNull()

// P-664: NaN if any element is NaN, as the functions of a list
public inline fun Sequence<Double>.max(): Double = this.toList().max()

public inline fun Sequence<Double>.min(): Double = this.toList().min()

public inline fun Sequence<Double>.maxOrNull(): Double? = this.toList().maxOrNull()

public inline fun Sequence<Double>.minOrNull(): Double? = this.toList().minOrNull()

public inline fun Sequence<Float>.max(): Float = this.toList().max()

public inline fun Sequence<Float>.min(): Float = this.toList().min()

public inline fun Sequence<Float>.maxOrNull(): Float? = this.toList().maxOrNull()

public inline fun Sequence<Float>.minOrNull(): Float? = this.toList().minOrNull()

public inline fun Sequence<Int>.sum(): Int {
    var total = 0
    for (element in this) {
        total += element
    }
    return total
}

public inline fun Sequence<Long>.sum(): Long {
    var total = 0L
    for (element in this) {
        total += element
    }
    return total
}

public inline fun Sequence<Double>.sum(): Double {
    var total = 0.0
    for (element in this) {
        total += element
    }
    return total
}

/** The mean as a `Double`; NaN for an empty sequence. */
public inline fun Sequence<Int>.average(): Double {
    var total = 0.0
    var count = 0
    for (element in this) {
        total += element.toDouble()
        count++
    }
    return total / count.toDouble()
}

public inline fun Sequence<Double>.average(): Double {
    var total = 0.0
    var count = 0
    for (element in this) {
        total += element
        count++
    }
    return total / count.toDouble()
}

public inline fun <T> Sequence<T>.sumOf(selector: (T) -> Int): Int {
    var total = 0
    for (element in this) {
        total += selector(element)
    }
    return total
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Sequence<T>.sumOf(selector: (T) -> Long): Long {
    var total = 0L
    for (element in this) {
        total += selector(element)
    }
    return total
}

@OverloadResolutionByLambdaReturnType
public inline fun <T> Sequence<T>.sumOf(selector: (T) -> Double): Double {
    var total = 0.0
    for (element in this) {
        total += selector(element)
    }
    return total
}

public inline fun <T> Sequence<T>.joinToString(separator: String = ", ", prefix: String = "", postfix: String = ""): String {
    val joined = StringBuilder()
    if (prefix != "") {
        joined.append(prefix)
    }
    var index = 0
    for (element in this) {
        if (index > 0) {
            joined.append(separator)
        }
        index++
        joined.append("${element}")
    }
    if (postfix != "") {
        joined.append(postfix)
    }
    return joined.toString()
}

public inline fun <T> Sequence<T>.joinToString(
    separator: String = ", ",
    prefix: String = "",
    postfix: String = "",
    transform: (T) -> String,
): String {
    val joined = StringBuilder()
    if (prefix != "") {
        joined.append(prefix)
    }
    var index = 0
    for (element in this) {
        if (index > 0) {
            joined.append(separator)
        }
        index++
        joined.append(transform(element))
    }
    if (postfix != "") {
        joined.append(postfix)
    }
    return joined.toString()
}

// ------------------------------------------------------------ more lazy operators (P-498)

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqPlus(\$0, \$1)")
public operator fun <T> Sequence<T>.plus(element: T): Sequence<T>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqConcat(\$0, \$1)")
public operator fun <T> Sequence<T>.plus(elements: Sequence<T>): Sequence<T>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqConcat(\$0, slices.Values(\$1))")
public operator fun <T> Sequence<T>.plus(elements: Collection<T>): Sequence<T>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqConcat(\$0, maps.Keys(\$1))")
public operator fun <T> Sequence<T>.plus(elements: Set<T>): Sequence<T>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqConcat(\$0, `github.com/CaspianVahagn/gokotlin/rt`.SeqOfIterable(\$1))")
public operator fun <T> Sequence<T>.plus(elements: Iterable<T>): Sequence<T>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqConcat(\$0, slices.Values(\$1))")
public operator fun <T> Sequence<T>.plus(elements: Array<out T>): Sequence<T>

public inline fun <T> Sequence<T>.plusElement(element: T): Sequence<T> = plus(element)

/** Without the first element equal to [element]. */
public inline operator fun <T> Sequence<T>.minus(element: T): Sequence<T> = seq { `yield` ->
    var removed = false
    for (x in this) {
        if (!removed && x == element) {
            removed = true
        } else if (!`yield`(x)) {
            return@seq
        }
    }
}

public inline fun <T> Sequence<T>.minusElement(element: T): Sequence<T> = minus(element)

// P-873: without the elements of a collection, every occurrence. As in Kotlin the collection is read when the sequence is walked, at each walk: a list, a set and an array where they
// are, any other `Iterable` and a sequence once at the start of the walk. One that is empty at the start removes nothing.

public inline operator fun <T> Sequence<T>.minus(elements: List<T>): Sequence<T> = seq { `yield` ->
    for (x in this) {
        if (x !in elements && !`yield`(x)) {
            return@seq
        }
    }
}

/** The list is not copied: `val s = a - gone; gone.add(1); s.toList()` is without the 1. */
public inline operator fun <T> Sequence<T>.minus(elements: MutableList<T>): Sequence<T> = seq { `yield` ->
    val all = elements.isEmpty()
    for (x in this) {
        if ((all || x !in elements) && !`yield`(x)) {
            return@seq
        }
    }
}

public inline operator fun <T> Sequence<T>.minus(elements: SetLike<T>): Sequence<T> = seq { `yield` ->
    val all = elements.isEmpty()
    for (x in this) {
        if ((all || x !in elements) && !`yield`(x)) {
            return@seq
        }
    }
}

public inline operator fun <T> Sequence<T>.minus(elements: Array<out T>): Sequence<T> = seq { `yield` ->
    for (x in this) {
        if (x !in elements && !`yield`(x)) {
            return@seq
        }
    }
}

public inline operator fun <T> Sequence<T>.minus(elements: Iterable<T>): Sequence<T> = seq { `yield` ->
    val gone = elements.toList()
    for (x in this) {
        if (x !in gone && !`yield`(x)) {
            return@seq
        }
    }
}

public inline operator fun <T> Sequence<T>.minus(elements: Sequence<T>): Sequence<T> = seq { `yield` ->
    val gone = elements.toList()
    for (x in this) {
        if (x !in gone && !`yield`(x)) {
            return@seq
        }
    }
}

@OverloadResolutionByLambdaReturnType
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqFlatMapSlice(\$0, \$1)")
public fun <T, R> Sequence<T>.flatMap(transform: (T) -> List<R>): Sequence<R>

@OverloadResolutionByLambdaReturnType
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqFlatMapSet(\$0, \$1)")
public fun <T, R> Sequence<T>.flatMap(transform: (T) -> Set<R>): Sequence<R>

@OverloadResolutionByLambdaReturnType
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqFlatMapIterable(\$0, \$1)")
public fun <T, R> Sequence<T>.flatMap(transform: (T) -> Iterable<R>): Sequence<R>

@OverloadResolutionByLambdaReturnType
public inline fun <T, R> Sequence<T>.flatMapIndexed(crossinline transform: (index: Int, T) -> List<R>): Sequence<R> = seq { `yield` ->
    var index = 0
    for (element in this) {
        for (inner in transform(index++, element)) {
            if (!`yield`(inner)) {
                return@seq
            }
        }
    }
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, R> Sequence<T>.flatMapIndexed(crossinline transform: (index: Int, T) -> Set<R>): Sequence<R> = seq { `yield` ->
    var index = 0
    for (element in this) {
        for (inner in transform(index++, element)) {
            if (!`yield`(inner)) {
                return@seq
            }
        }
    }
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, R> Sequence<T>.flatMapIndexed(crossinline transform: (index: Int, T) -> Iterable<R>): Sequence<R> = seq { `yield` ->
    var index = 0
    for (element in this) {
        for (inner in transform(index++, element)) {
            if (!`yield`(inner)) {
                return@seq
            }
        }
    }
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, R> Sequence<T>.flatMapIndexed(crossinline transform: (index: Int, T) -> Sequence<R>): Sequence<R> = seq { `yield` ->
    var index = 0
    for (element in this) {
        for (inner in transform(index++, element)) {
            if (!`yield`(inner)) {
                return@seq
            }
        }
    }
}

/** Windows of [size] elements, each [step] after the one before; each is a new list. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqWindowed(\$0, \$1, \$2, \$3)")
public fun <T> Sequence<T>.windowed(size: Int, step: Int = 1, partialWindows: Boolean = false): Sequence<List<T>>

public inline fun <T, R> Sequence<T>.windowed(size: Int, step: Int = 1, partialWindows: Boolean = false, noinline transform: (List<T>) -> R): Sequence<R> =
    windowed(size, step, partialWindows).map(transform)

public inline fun <T, R> Sequence<T>.chunked(size: Int, noinline transform: (List<T>) -> R): Sequence<R> = chunked(size).map(transform)

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqZipWithNext(\$0, \$1)")
public fun <T, R> Sequence<T>.zipWithNext(transform: (a: T, b: T) -> R): Sequence<R>

public inline fun <T> Sequence<T>.zipWithNext(): Sequence<Pair<T, T>> = zipWithNext { a, b -> Pair(a, b) }

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqRunningFold(\$0, \$1, \$2)")
public fun <T, R> Sequence<T>.runningFold(initial: R, operation: (acc: R, T) -> R): Sequence<R>

public inline fun <T, R> Sequence<T>.scan(initial: R, noinline operation: (acc: R, T) -> R): Sequence<R> = runningFold(initial, operation)

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SeqRunningReduce(\$0, \$1)")
public fun <T> Sequence<T>.runningReduce(operation: (acc: T, T) -> T): Sequence<T>

public inline fun <T, K> Sequence<T>.distinctBy(crossinline selector: (T) -> K): Sequence<T> = seq { `yield` ->
    val seen = mutableSetOf<K>()
    for (element in this) {
        val key = selector(element)
        if (!seen.contains(key)) {
            seen.add(key)
            if (!`yield`(element)) {
                return@seq
            }
        }
    }
}

public inline fun <T> Sequence<T>.filterIndexed(crossinline predicate: (index: Int, T) -> Boolean): Sequence<T> = seq { `yield` ->
    var index = 0
    for (element in this) {
        if (predicate(index++, element) && !`yield`(element)) {
            return@seq
        }
    }
}

public inline fun <T, R : Any> Sequence<T>.mapIndexedNotNull(crossinline transform: (index: Int, T) -> R?): Sequence<R> = seq { `yield` ->
    var index = 0
    for (element in this) {
        val mapped = transform(index++, element)
        if (mapped != null && !`yield`(mapped!!)) {
            return@seq
        }
    }
}

public inline fun <reified R> Sequence<Any?>.filterIsInstance(): Sequence<R> = seq { `yield` ->
    for (element in this) {
        if (element is R && !`yield`(element)) {
            return@seq
        }
    }
}

public inline fun <T> Sequence<T>.onEachIndexed(crossinline action: (index: Int, T) -> Unit): Sequence<T> = seq { `yield` ->
    var index = 0
    for (element in this) {
        action(index++, element)
        if (!`yield`(element)) {
            return@seq
        }
    }
}

public inline fun <T : Any> Sequence<T?>.requireNoNulls(): Sequence<T> = seq { `yield` ->
    for (element in this) {
        if (element == null) {
            throw IllegalArgumentException("null element found in the sequence.")
        }
        if (!`yield`(element!!)) {
            return@seq
        }
    }
}

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Sequence<T>.sortedByDescending(crossinline selector: (T) -> K): Sequence<T> = seq { `yield` ->
    for (element in toList().sortedByDescending(selector)) {
        if (!`yield`(element)) {
            return@seq
        }
    }
}

// ------------------------------------------------------------ terminal operations of P-498: the loops of the `Iterable` functions over the sequence itself

/** The source of those loops; only the compiler knows it (IterableSources.walked). */
@PublishedApi
internal fun <T> Sequence<T>.walk(): Iterable<T>

public inline fun <S, T : S> Sequence<T>.reduceOrNull(operation: (acc: S, T) -> S): S? = walk().reduceOrNull(operation)

public inline fun Sequence<Byte>.sum(): Int = walk().sum()

public inline fun Sequence<Short>.sum(): Int = walk().sum()

public inline fun Sequence<Float>.sum(): Float = walk().sum()

public inline fun Sequence<UByte>.sum(): UInt = walk().sum()

public inline fun Sequence<UShort>.sum(): UInt = walk().sum()

public inline fun Sequence<UInt>.sum(): UInt = walk().sum()

public inline fun Sequence<ULong>.sum(): ULong = walk().sum()

public inline fun Sequence<Long>.average(): Double = walk().average()

public inline fun Sequence<Byte>.average(): Double = walk().average()

public inline fun Sequence<Short>.average(): Double = walk().average()

public inline fun Sequence<Float>.average(): Double = walk().average()

public inline fun <T> Sequence<T>.sumOf(selector: (T) -> UInt): UInt = walk().sumOf(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T> Sequence<T>.sumOf(selector: (T) -> ULong): ULong = walk().sumOf(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T, R : Comparable<R>> Sequence<T>.minOf(selector: (T) -> R): R = walk().minOf(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T> Sequence<T>.minOf(selector: (T) -> Double): Double = walk().minOf(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T> Sequence<T>.minOf(selector: (T) -> Float): Float = walk().minOf(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T, R : Comparable<R>> Sequence<T>.maxOf(selector: (T) -> R): R = walk().maxOf(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T> Sequence<T>.maxOf(selector: (T) -> Double): Double = walk().maxOf(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T> Sequence<T>.maxOf(selector: (T) -> Float): Float = walk().maxOf(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T, R : Comparable<R>> Sequence<T>.minOfOrNull(selector: (T) -> R): R? = walk().minOfOrNull(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T> Sequence<T>.minOfOrNull(selector: (T) -> Double): Double? = walk().minOfOrNull(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T> Sequence<T>.minOfOrNull(selector: (T) -> Float): Float? = walk().minOfOrNull(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T, R : Comparable<R>> Sequence<T>.maxOfOrNull(selector: (T) -> R): R? = walk().maxOfOrNull(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T> Sequence<T>.maxOfOrNull(selector: (T) -> Double): Double? = walk().maxOfOrNull(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T> Sequence<T>.maxOfOrNull(selector: (T) -> Float): Float? = walk().maxOfOrNull(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Sequence<T>.minBy(selector: (T) -> K): T = walk().minBy(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Sequence<T>.maxBy(selector: (T) -> K): T = walk().maxBy(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Sequence<T>.minByOrNull(selector: (T) -> K): T? = walk().minByOrNull(selector)

@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> Sequence<T>.maxByOrNull(selector: (T) -> K): T? = walk().maxByOrNull(selector)

public inline fun <T> Sequence<T>.findLast(predicate: (T) -> Boolean): T? = walk().lastOrNull(predicate)

public inline fun <T> Sequence<T>.last(predicate: (T) -> Boolean): T {
    var found = false
    var last: T
    for (element in this) {
        if (predicate(element)) {
            last = element
            found = true
        }
    }
    if (!found) {
        panicEmptyCollection("Sequence contains no element matching the predicate.")
    }
    return last
}

public inline fun <T> Sequence<T>.lastOrNull(predicate: (T) -> Boolean): T? = walk().lastOrNull(predicate)

public inline fun <T> Sequence<T>.singleOrNull(): T? {
    var single: T? = null
    var found = false
    for (element in this) {
        if (found) {
            single = null
            break
        }
        single = element
        found = true
    }
    return single
}

public inline fun <T> Sequence<T>.singleOrNull(predicate: (T) -> Boolean): T? = walk().singleOrNull(predicate)

public inline fun <T> Sequence<T>.single(predicate: (T) -> Boolean): T {
    var found = false
    var single: T
    for (element in this) {
        if (predicate(element)) {
            if (found) {
                throw IllegalArgumentException("Sequence contains more than one matching element.")
            }
            single = element
            found = true
        }
    }
    if (!found) {
        panicEmptyCollection("Sequence contains no element matching the predicate.")
    }
    return single
}

public inline fun <T> Sequence<T>.elementAtOrElse(index: Int, defaultValue: (Int) -> T): T = walk().elementAtOrElse(index, defaultValue)

public inline fun <T, R : Any> Sequence<T>.firstNotNullOfOrNull(transform: (T) -> R?): R? = walk().firstNotNullOfOrNull(transform)

public inline fun <T, R : Any> Sequence<T>.firstNotNullOf(transform: (T) -> R?): R = walk().firstNotNullOf(transform)

public inline fun <T, K> Sequence<T>.groupBy(keySelector: (T) -> K): Map<K, List<T>> = walk().groupBy(keySelector)

public inline fun <T, K, V> Sequence<T>.groupBy(keySelector: (T) -> K, valueTransform: (T) -> V): Map<K, List<V>> = walk().groupBy(keySelector, valueTransform)

public inline fun <T, K, V> Sequence<T>.associate(transform: (T) -> Pair<K, V>): Map<K, V> = walk().associate(transform)

public inline fun <T, K> Sequence<T>.associateBy(keySelector: (T) -> K): Map<K, T> = walk().associateBy(keySelector)

public inline fun <T, K, V> Sequence<T>.associateBy(keySelector: (T) -> K, valueTransform: (T) -> V): Map<K, V> = walk().associateBy(keySelector, valueTransform)

public inline fun <T, V> Sequence<T>.associateWith(valueSelector: (T) -> V): Map<T, V> = walk().associateWith(valueSelector)

public inline fun <T, K, M : MutableMapLike<in K, MutableList<T>>> Sequence<T>.groupByTo(destination: M, keySelector: (T) -> K): M = walk().groupByTo(destination, keySelector)

public inline fun <T, K, V, M : MutableMapLike<in K, MutableList<V>>> Sequence<T>.groupByTo(destination: M, keySelector: (T) -> K, valueTransform: (T) -> V): M =
    walk().groupByTo(destination, keySelector, valueTransform)

public inline fun <T, K, V, M : MutableMapLike<in K, in V>> Sequence<T>.associateTo(destination: M, transform: (T) -> Pair<K, V>): M = walk().associateTo(destination, transform)

public inline fun <T, K, M : MutableMapLike<in K, in T>> Sequence<T>.associateByTo(destination: M, keySelector: (T) -> K): M = walk().associateByTo(destination, keySelector)

public inline fun <T, V, M : MutableMapLike<in T, in V>> Sequence<T>.associateWithTo(destination: M, valueSelector: (T) -> V): M = walk().associateWithTo(destination, valueSelector)

public inline fun <T> Sequence<T>.partition(predicate: (T) -> Boolean): Pair<List<T>, List<T>> = walk().partition(predicate)

public inline fun <K, V> Sequence<Pair<K, V>>.toMap(): Map<K, V> = walk().toMap()

public inline fun <K, V, M : MutableMapLike<in K, in V>> Sequence<Pair<K, V>>.toMap(destination: M): M = walk().toMap(destination)

public inline fun <A, B> Sequence<Pair<A, B>>.unzip(): Pair<List<A>, List<B>> = walk().unzip()

public inline fun <T> Sequence<T>.toMutableSet(): MutableSet<T> = walk().toMutableSet()

public inline fun <T> Sequence<T>.toHashSet(): MutableSet<T> = walk().toMutableSet()

public inline fun <T, K> Sequence<T>.groupingBy(noinline keySelector: (T) -> K): Grouping<T, K> = walk().groupingBy(keySelector)

public inline fun <T, C : MutableList<in T>> Sequence<T>.toCollection(destination: C): C = walk().toCollection(destination)

public inline fun <T, R, C : MutableList<in R>> Sequence<T>.mapTo(destination: C, transform: (T) -> R): C = walk().mapTo(destination, transform)

public inline fun <T, R : Any, C : MutableList<in R>> Sequence<T>.mapNotNullTo(destination: C, transform: (T) -> R?): C = walk().mapNotNullTo(destination, transform)

public inline fun <T, C : MutableList<in T>> Sequence<T>.filterTo(destination: C, predicate: (T) -> Boolean): C = walk().filterTo(destination, predicate)

public inline fun <T, C : MutableList<in T>> Sequence<T>.filterNotTo(destination: C, predicate: (T) -> Boolean): C = walk().filterNotTo(destination, predicate)

public inline fun <T, C : MutableSetLike<in T>> Sequence<T>.toCollection(destination: C): C = walk().toCollection(destination)

public inline fun <T, R, C : MutableSetLike<in R>> Sequence<T>.mapTo(destination: C, transform: (T) -> R): C = walk().mapTo(destination, transform)

public inline fun <T, R : Any, C : MutableSetLike<in R>> Sequence<T>.mapNotNullTo(destination: C, transform: (T) -> R?): C = walk().mapNotNullTo(destination, transform)

public inline fun <T, C : MutableSetLike<in T>> Sequence<T>.filterTo(destination: C, predicate: (T) -> Boolean): C = walk().filterTo(destination, predicate)

public inline fun <T, C : MutableSetLike<in T>> Sequence<T>.filterNotTo(destination: C, predicate: (T) -> Boolean): C = walk().filterNotTo(destination, predicate)

public inline fun <T, R, C : MutableList<in R>> Sequence<T>.flatMapTo(destination: C, transform: (T) -> List<R>): C = walk().flatMapTo(destination, transform)

@OverloadResolutionByLambdaReturnType
public inline fun <T, R, C : MutableList<in R>> Sequence<T>.flatMapTo(destination: C, transform: (T) -> Set<R>): C = walk().flatMapTo(destination, transform)

@OverloadResolutionByLambdaReturnType
public inline fun <T, R, C : MutableList<in R>> Sequence<T>.flatMapTo(destination: C, transform: (T) -> Iterable<R>): C = walk().flatMapTo(destination, transform)

@OverloadResolutionByLambdaReturnType
public inline fun <T, R, C : MutableList<in R>> Sequence<T>.flatMapTo(destination: C, transform: (T) -> Sequence<R>): C = walk().flatMapTo(destination, transform)

public inline fun <T, R, C : MutableSetLike<in R>> Sequence<T>.flatMapTo(destination: C, transform: (T) -> List<R>): C = walk().flatMapTo(destination, transform)

@OverloadResolutionByLambdaReturnType
public inline fun <T, R, C : MutableSetLike<in R>> Sequence<T>.flatMapTo(destination: C, transform: (T) -> Set<R>): C = walk().flatMapTo(destination, transform)

@OverloadResolutionByLambdaReturnType
public inline fun <T, R, C : MutableSetLike<in R>> Sequence<T>.flatMapTo(destination: C, transform: (T) -> Iterable<R>): C = walk().flatMapTo(destination, transform)

@OverloadResolutionByLambdaReturnType
public inline fun <T, R, C : MutableSetLike<in R>> Sequence<T>.flatMapTo(destination: C, transform: (T) -> Sequence<R>): C = walk().flatMapTo(destination, transform)

public inline fun <T> Sequence<T>.joinTo(buffer: StringBuilder, separator: String = ", ", prefix: String = "", postfix: String = "", limit: Int = -1, truncated: String = "..."): StringBuilder = walk().joinTo(buffer, separator, prefix, postfix, limit, truncated)

public inline fun <T> Sequence<T>.joinTo(buffer: StringBuilder, separator: String = ", ", prefix: String = "", postfix: String = "", limit: Int = -1, truncated: String = "...", transform: (T) -> String): StringBuilder = walk().joinTo(buffer, separator, prefix, postfix, limit, truncated, transform)

public inline fun <T> Sequence<T>.joinToString(separator: String = ", ", prefix: String = "", postfix: String = "", limit: Int, truncated: String = "..."): String = walk().joinToString(separator, prefix, postfix, limit, truncated)

public inline fun <T> Sequence<T>.joinToString(separator: String = ", ", prefix: String = "", postfix: String = "", limit: Int, truncated: String = "...", transform: (T) -> String): String = walk().joinToString(separator, prefix, postfix, limit, truncated, transform)

public inline fun <T> Sequence<T>.single(): T {
    var found = false
    var single: T
    for (element in this) {
        if (found) {
            throw IllegalArgumentException("Sequence has more than one element.")
        }
        single = element
        found = true
    }
    if (!found) {
        panicEmptyCollection("Sequence is empty.")
    }
    return single
}

public inline fun <T> Sequence<T>.indexOfFirst(predicate: (T) -> Boolean): Int {
    var index = 0
    var found = -1
    for (element in this) {
        if (predicate(element)) {
            found = index
            break
        }
        index++
    }
    return found
}

public inline fun <T> Sequence<T>.indexOfLast(predicate: (T) -> Boolean): Int {
    var index = 0
    var found = -1
    for (element in this) {
        if (predicate(element)) {
            found = index
        }
        index++
    }
    return found
}

@AsksArgument
public inline fun <T> Sequence<T>.indexOf(element: T): Int = indexOfFirst { it == element }

@AsksArgument
public inline fun <T> Sequence<T>.lastIndexOf(element: T): Int = indexOfLast { it == element }

public inline fun <T, R> Sequence<T>.foldIndexed(initial: R, operation: (index: Int, acc: R, T) -> R): R {
    var accumulator = initial
    var index = 0
    for (element in this) {
        accumulator = operation(index++, accumulator, element)
    }
    return accumulator
}


// ------------------------------------------------------------ the builder with `yield` (P-505, ADR-0023 amendments)

/**
 * The receiver of the block of [sequence] and of helper functions `suspend fun SequenceScope<T>.f()`: Go's `yield`, `func(T) bool`. There is no coroutine: the backend
 * (SequenceScopeLowering) makes `yield(v)` the statement `if !yield(v) { return }`. `@RestrictsSuspension`: the block may only call `yield`, `yieldAll` and such helpers.
 */
@RestrictsSuspension
public abstract class SequenceScope<in T> private constructor() {
    /** Hands [value] to the consumer; the code behind it runs when the consumer asks for the next element. */
    public abstract suspend fun yield(value: T)

    /** Every element that [iterator] still has. */
    public suspend inline fun yieldAll(iterator: Iterator<T>) {
        while (iterator.hasNext()) {
            yield(iterator.next())
        }
    }

    public suspend inline fun yieldAll(elements: Iterable<T>) {
        for (element in elements) {
            yield(element)
        }
    }

    // `List` and `Set` have loops of their own (a Go `range`), without an `rt.Iterable` in between
    public suspend inline fun yieldAll(elements: List<T>) {
        for (element in elements) {
            yield(element)
        }
    }

    public suspend inline fun yieldAll(elements: Set<T>) {
        for (element in elements) {
            yield(element)
        }
    }

    /** The elements of [sequence], which may be infinite: then the code behind the call never runs. */
    public suspend inline fun yieldAll(sequence: Sequence<T>) {
        for (element in sequence) {
            yield(element)
        }
    }
}

/**
 * The sequence of the values that [block] yields: `sequence { yield(1); yieldAll(xs) }`. The block is the Go function literal of the sequence, `func(yield func(T) bool) { ... }`:
 * it runs from its start for each iteration, up to the element at which the consumer stops. Its `finally` blocks run then too (Go's rule; the JVM leaves them out).
 */
@GoIntrinsic("\$0")
public fun <T> sequence(block: suspend SequenceScope<T>.() -> Unit): Sequence<T>

@Deprecated("`iterator { yield(x) }` is not provided: an iterator that is read by hand would have to be stopped, and nobody would do that (ADR-0023). Use `sequence { yield(x) }` with `for`, `zip` or `toList()`, or a class with `hasNext()` and `next()`", level = DeprecationLevel.ERROR)
public fun <T> iterator(block: suspend SequenceScope<T>.() -> Unit): Iterator<T>

@Deprecated("`asIterable()` of a Sequence is not provided: the iterators of the Iterable would have to be stopped, and nobody would do that (ADR-0023). Use the sequence itself, or `toList()`", level = DeprecationLevel.ERROR)
public fun <T> Sequence<T>.asIterable(): Iterable<T>
