@file:Suppress("NOTHING_TO_INLINE", "NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.text

import gokotlin.internal.lastChar
import gokotlin.internal.lastRuneWidth
import kotlin.collections.panicEmptyCollection
import gokotlin.internal.runeWidth

// P-500 (ADR-0061): the functions of a `String` that see its characters. A function that visits them walks the code points, as `for (c in s)` does; a function
// with an index counts bytes. The forwarders of `walkChars()` are the loop of the `Iterable` function over the string (ADR-0064), no list is made; they were
// generated once from the signatures, edit by hand from here on.

/** Marker: the characters of the string as what the loop of an `Iterable` function walks; ForLoopsLowering walks the string itself. */
@PublishedApi
internal fun String.walkChars(): Iterable<Char>

public inline fun <R> String.fold(initial: R, operation: (acc: R, Char) -> R): R = walkChars().fold(initial, operation)
public inline fun String.reduce(operation: (acc: Char, Char) -> Char): Char = walkChars().reduce(operation)
public inline fun String.reduceOrNull(operation: (acc: Char, Char) -> Char): Char? = walkChars().reduceOrNull(operation)
public inline fun String.sumOf(selector: (Char) -> Int): Int = walkChars().sumOf(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.sumOf(selector: (Char) -> Long): Long = walkChars().sumOf(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.sumOf(selector: (Char) -> Double): Double = walkChars().sumOf(selector)
public inline fun String.min(): Char = walkChars().min()
public inline fun String.minOrNull(): Char? = walkChars().minOrNull()
public inline fun String.max(): Char = walkChars().max()
public inline fun String.maxOrNull(): Char? = walkChars().maxOrNull()
@OverloadResolutionByLambdaReturnType
public inline fun <K : Comparable<K>> String.minBy(selector: (Char) -> K): Char = walkChars().minBy(selector)
@OverloadResolutionByLambdaReturnType
public inline fun <K : Comparable<K>> String.minByOrNull(selector: (Char) -> K): Char? = walkChars().minByOrNull(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.minBy(selector: (Char) -> Double): Char = walkChars().minBy(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.minByOrNull(selector: (Char) -> Double): Char? = walkChars().minByOrNull(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.minBy(selector: (Char) -> Float): Char = walkChars().minBy(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.minByOrNull(selector: (Char) -> Float): Char? = walkChars().minByOrNull(selector)
@OverloadResolutionByLambdaReturnType
public inline fun <K : Comparable<K>> String.maxBy(selector: (Char) -> K): Char = walkChars().maxBy(selector)
@OverloadResolutionByLambdaReturnType
public inline fun <K : Comparable<K>> String.maxByOrNull(selector: (Char) -> K): Char? = walkChars().maxByOrNull(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.maxBy(selector: (Char) -> Double): Char = walkChars().maxBy(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.maxByOrNull(selector: (Char) -> Double): Char? = walkChars().maxByOrNull(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.maxBy(selector: (Char) -> Float): Char = walkChars().maxBy(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.maxByOrNull(selector: (Char) -> Float): Char? = walkChars().maxByOrNull(selector)
@OverloadResolutionByLambdaReturnType
public inline fun <R : Comparable<R>> String.minOf(selector: (Char) -> R): R = walkChars().minOf(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.minOf(selector: (Char) -> Double): Double = walkChars().minOf(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.minOf(selector: (Char) -> Float): Float = walkChars().minOf(selector)
@OverloadResolutionByLambdaReturnType
public inline fun <R : Comparable<R>> String.maxOf(selector: (Char) -> R): R = walkChars().maxOf(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.maxOf(selector: (Char) -> Double): Double = walkChars().maxOf(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.maxOf(selector: (Char) -> Float): Float = walkChars().maxOf(selector)
@OverloadResolutionByLambdaReturnType
public inline fun <R : Comparable<R>> String.minOfOrNull(selector: (Char) -> R): R? = walkChars().minOfOrNull(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.minOfOrNull(selector: (Char) -> Double): Double? = walkChars().minOfOrNull(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.minOfOrNull(selector: (Char) -> Float): Float? = walkChars().minOfOrNull(selector)
@OverloadResolutionByLambdaReturnType
public inline fun <R : Comparable<R>> String.maxOfOrNull(selector: (Char) -> R): R? = walkChars().maxOfOrNull(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.maxOfOrNull(selector: (Char) -> Double): Double? = walkChars().maxOfOrNull(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.maxOfOrNull(selector: (Char) -> Float): Float? = walkChars().maxOfOrNull(selector)
public inline fun String.maxWithOrNull(comparator: Comparator<in Char>): Char? = walkChars().maxWithOrNull(comparator)
public inline fun String.minWithOrNull(comparator: Comparator<in Char>): Char? = walkChars().minWithOrNull(comparator)
public inline fun String.forEach(action: (Char) -> Unit) = walkChars().forEach(action)
public inline fun String.forEachIndexed(action: (index: Int, Char) -> Unit) = walkChars().forEachIndexed(action)
public inline fun <R> String.map(transform: (Char) -> R): List<R> = walkChars().map(transform)
public inline fun <R> String.mapIndexed(transform: (index: Int, Char) -> R): List<R> = walkChars().mapIndexed(transform)
public inline fun <R> String.flatMap(transform: (Char) -> List<R>): List<R> = walkChars().flatMap(transform)
public inline fun <K> String.groupBy(keySelector: (Char) -> K): Map<K, List<Char>> = walkChars().groupBy(keySelector)
public inline fun <K, V> String.associate(transform: (Char) -> Pair<K, V>): Map<K, V> = walkChars().associate(transform)
public inline fun <K> String.associateBy(keySelector: (Char) -> K): Map<K, Char> = walkChars().associateBy(keySelector)
public inline fun <V> String.associateWith(valueSelector: (Char) -> V): Map<Char, V> = walkChars().associateWith(valueSelector)
public inline fun String.toMutableList(): MutableList<Char> = walkChars().toMutableList()
public inline fun String.toSet(): Set<Char> = walkChars().toSet()
public inline fun <R : Any> String.firstNotNullOfOrNull(transform: (Char) -> R?): R? = walkChars().firstNotNullOfOrNull(transform)
public inline fun <R : Any> String.firstNotNullOf(transform: (Char) -> R?): R = walkChars().firstNotNullOf(transform)
public inline fun String.sumOf(selector: (Char) -> UInt): UInt = walkChars().sumOf(selector)
@OverloadResolutionByLambdaReturnType
public inline fun String.sumOf(selector: (Char) -> ULong): ULong = walkChars().sumOf(selector)
public inline fun <R> String.foldIndexed(initial: R, operation: (index: Int, acc: R, Char) -> R): R = walkChars().foldIndexed(initial, operation)
public inline fun String.reduceIndexed(operation: (index: Int, acc: Char, Char) -> Char): Char = walkChars().reduceIndexed(operation)
public inline fun String.reduceIndexedOrNull(operation: (index: Int, acc: Char, Char) -> Char): Char? = walkChars().reduceIndexedOrNull(operation)
public inline fun <R> String.runningFold(initial: R, operation: (acc: R, Char) -> R): List<R> = walkChars().runningFold(initial, operation)
public inline fun <R> String.runningFoldIndexed(initial: R, operation: (index: Int, acc: R, Char) -> R): List<R> = walkChars().runningFoldIndexed(initial, operation)
public inline fun <R> String.scan(initial: R, operation: (acc: R, Char) -> R): List<R> = walkChars().scan(initial, operation)
public inline fun <R> String.scanIndexed(initial: R, operation: (index: Int, acc: R, Char) -> R): List<R> = walkChars().scanIndexed(initial, operation)
public inline fun String.runningReduce(operation: (acc: Char, Char) -> Char): List<Char> = walkChars().runningReduce(operation)
public inline fun String.runningReduceIndexed(operation: (index: Int, acc: Char, Char) -> Char): List<Char> = walkChars().runningReduceIndexed(operation)
public inline fun <R : Any> String.mapIndexedNotNull(transform: (index: Int, Char) -> R?): List<R> = walkChars().mapIndexedNotNull(transform)
@OverloadResolutionByLambdaReturnType
public inline fun <R> String.flatMap(transform: (Char) -> Set<R>): List<R> = walkChars().flatMap(transform)
@OverloadResolutionByLambdaReturnType
public inline fun <R> String.flatMap(transform: (Char) -> Iterable<R>): List<R> = walkChars().flatMap(transform)
public inline fun <K, V> String.groupBy(keySelector: (Char) -> K, valueTransform: (Char) -> V): Map<K, List<V>> = walkChars().groupBy(keySelector, valueTransform)
public inline fun <K, V> String.associateBy(keySelector: (Char) -> K, valueTransform: (Char) -> V): Map<K, V> = walkChars().associateBy(keySelector, valueTransform)
public inline fun <K, M : MutableMapLike<in K, MutableList<Char>>> String.groupByTo(destination: M, keySelector: (Char) -> K): M = walkChars().groupByTo(destination, keySelector)

public inline fun <K, V, M : MutableMapLike<in K, MutableList<V>>> String.groupByTo(destination: M, keySelector: (Char) -> K, valueTransform: (Char) -> V): M =
    walkChars().groupByTo(destination, keySelector, valueTransform)
public inline fun <K, V, M : MutableMapLike<in K, in V>> String.associateTo(destination: M, transform: (Char) -> Pair<K, V>): M = walkChars().associateTo(destination, transform)
public inline fun <K, M : MutableMapLike<in K, in Char>> String.associateByTo(destination: M, keySelector: (Char) -> K): M = walkChars().associateByTo(destination, keySelector)
public inline fun <V, M : MutableMapLike<in Char, in V>> String.associateWithTo(destination: M, valueSelector: (Char) -> V): M = walkChars().associateWithTo(destination, valueSelector)
public inline fun <K> String.groupingBy(noinline keySelector: (Char) -> K): Grouping<Char, K> = walkChars().groupingBy(keySelector)
public inline fun <C : MutableList<in Char>> String.toCollection(destination: C): C = walkChars().toCollection(destination)
public inline fun <C : MutableSet<in Char>> String.toCollection(destination: C): C = walkChars().toCollection(destination)
public inline fun <R, C : MutableList<in R>> String.mapTo(destination: C, transform: (Char) -> R): C = walkChars().mapTo(destination, transform)
public inline fun <R, C : MutableSet<in R>> String.mapTo(destination: C, transform: (Char) -> R): C = walkChars().mapTo(destination, transform)
public inline fun <R, C : MutableList<in R>> String.mapIndexedTo(destination: C, transform: (index: Int, Char) -> R): C = walkChars().mapIndexedTo(destination, transform)
public inline fun <R : Any, C : MutableList<in R>> String.mapNotNullTo(destination: C, transform: (Char) -> R?): C = walkChars().mapNotNullTo(destination, transform)
public inline fun <R : Any, C : MutableSet<in R>> String.mapNotNullTo(destination: C, transform: (Char) -> R?): C = walkChars().mapNotNullTo(destination, transform)
public inline fun <C : MutableList<in Char>> String.filterTo(destination: C, predicate: (Char) -> Boolean): C = walkChars().filterTo(destination, predicate)
public inline fun <C : MutableSet<in Char>> String.filterTo(destination: C, predicate: (Char) -> Boolean): C = walkChars().filterTo(destination, predicate)
public inline fun <C : MutableList<in Char>> String.filterNotTo(destination: C, predicate: (Char) -> Boolean): C = walkChars().filterNotTo(destination, predicate)
public inline fun <C : MutableSet<in Char>> String.filterNotTo(destination: C, predicate: (Char) -> Boolean): C = walkChars().filterNotTo(destination, predicate)
public inline fun <R, C : MutableList<in R>> String.flatMapTo(destination: C, transform: (Char) -> List<R>): C = walkChars().flatMapTo(destination, transform)
@OverloadResolutionByLambdaReturnType
public inline fun <R, C : MutableList<in R>> String.flatMapTo(destination: C, transform: (Char) -> Set<R>): C = walkChars().flatMapTo(destination, transform)
@OverloadResolutionByLambdaReturnType
public inline fun <R, C : MutableList<in R>> String.flatMapTo(destination: C, transform: (Char) -> Iterable<R>): C = walkChars().flatMapTo(destination, transform)
public inline fun <R, C : MutableSetLike<in R>> String.flatMapTo(destination: C, transform: (Char) -> List<R>): C = walkChars().flatMapTo(destination, transform)
@OverloadResolutionByLambdaReturnType
public inline fun <R, C : MutableSetLike<in R>> String.flatMapTo(destination: C, transform: (Char) -> Set<R>): C = walkChars().flatMapTo(destination, transform)
@OverloadResolutionByLambdaReturnType
public inline fun <R, C : MutableSetLike<in R>> String.flatMapTo(destination: C, transform: (Char) -> Iterable<R>): C = walkChars().flatMapTo(destination, transform)
public inline fun String.toHashSet(): MutableSet<Char> = walkChars().toHashSet()
public inline fun String.slice(indices: Iterable<Int>): List<Char> = toList().slice(indices)
public inline fun <R> String.foldRight(initial: R, operation: (Char, acc: R) -> R): R = toList().foldRight(initial, operation)
public inline fun <R> String.foldRightIndexed(initial: R, operation: (index: Int, Char, acc: R) -> R): R = toList().foldRightIndexed(initial, operation)
public inline fun String.reduceRight(operation: (Char, acc: Char) -> Char): Char = toList().reduceRight(operation)
public inline fun String.reduceRightIndexed(operation: (index: Int, Char, acc: Char) -> Char): Char = toList().reduceRightIndexed(operation)
public inline fun String.reduceRightOrNull(operation: (Char, acc: Char) -> Char): Char? = toList().reduceRightOrNull(operation)

/** The `Char` that starts at byte index [index], or null outside of the string. */
public inline fun String.getOrNull(index: Int): Char? = if (index >= 0 && index < length) this[index] else null

public inline fun String.getOrElse(index: Int, defaultValue: (Int) -> Char): Char = if (index >= 0 && index < length) this[index] else defaultValue(index)

public inline fun String.elementAt(index: Int): Char = this[index]

public inline fun String.elementAtOrNull(index: Int): Char? = getOrNull(index)

public inline fun String.elementAtOrElse(index: Int, defaultValue: (Int) -> Char): Char = getOrElse(index, defaultValue)

public inline fun String.firstOrNull(): Char? = if (isEmpty()) null else this[0]

public inline fun String.lastOrNull(): Char? = if (isEmpty()) null else lastChar(this)

public inline fun String.first(predicate: (Char) -> Boolean): Char {
    for (c in this) {
        if (predicate(c)) {
            return c
        }
    }
    panicEmptyCollection("Char sequence contains no character matching the predicate.")
}

public inline fun String.firstOrNull(predicate: (Char) -> Boolean): Char? {
    for (c in this) {
        if (predicate(c)) {
            return c
        }
    }
    return null
}

public inline fun String.find(predicate: (Char) -> Boolean): Char? = firstOrNull(predicate)

/** The characters are tested from the end, as in Kotlin. */
public inline fun String.lastOrNull(predicate: (Char) -> Boolean): Char? {
    var end = length
    while (end > 0) {
        val head = substring(0, end)
        val c = lastChar(head)
        if (predicate(c)) {
            return c
        }
        end -= lastRuneWidth(head)
    }
    return null
}

public inline fun String.findLast(predicate: (Char) -> Boolean): Char? = lastOrNull(predicate)

public inline fun String.last(predicate: (Char) -> Boolean): Char {
    var end = length
    while (end > 0) {
        val head = substring(0, end)
        val c = lastChar(head)
        if (predicate(c)) {
            return c
        }
        end -= lastRuneWidth(head)
    }
    panicEmptyCollection("Char sequence contains no character matching the predicate.")
}

/** The only character; none fails with NoSuchElementException, more than one with IllegalArgumentException. */
public inline fun String.single(): Char {
    if (isEmpty()) {
        panicEmptyCollection("Char sequence is empty.")
    }
    require(runeWidth(this, 0) == length) { "Char sequence has more than one element." }
    return this[0]
}

public inline fun String.single(predicate: (Char) -> Boolean): Char {
    var found = false
    var result = ' '
    for (c in this) {
        if (predicate(c)) {
            require(!found) { "Char sequence contains more than one matching element." }
            found = true
            result = c
        }
    }
    if (!found) {
        panicEmptyCollection("Char sequence contains no character matching the predicate.")
    }
    return result
}

public inline fun String.singleOrNull(): Char? = if (isNotEmpty() && runeWidth(this, 0) == length) this[0] else null

public inline fun String.singleOrNull(predicate: (Char) -> Boolean): Char? {
    var result: Char? = null
    for (c in this) {
        if (predicate(c)) {
            if (result != null) {
                return null
            }
            result = c
        }
    }
    return result
}

/** True when the string is not empty. */
public inline fun String.any(): Boolean = isNotEmpty()

/** The byte index of the first character that [predicate] accepts, or -1. */
public inline fun String.indexOfFirst(predicate: (Char) -> Boolean): Int {
    var i = 0
    while (i < length) {
        if (predicate(this[i])) {
            return i
        }
        i += runeWidth(this, i)
    }
    return -1
}

/** The byte index of the last character that [predicate] accepts, or -1; tested from the end, as in Kotlin. */
public inline fun String.indexOfLast(predicate: (Char) -> Boolean): Int {
    var end = length
    while (end > 0) {
        val head = substring(0, end)
        end -= lastRuneWidth(head)
        if (predicate(lastChar(head))) {
            return end
        }
    }
    return -1
}

public inline fun String.takeWhile(predicate: (Char) -> Boolean): String {
    var end = 0
    while (end < length && predicate(this[end])) {
        end += runeWidth(this, end)
    }
    return substring(0, end)
}

public inline fun String.dropWhile(predicate: (Char) -> Boolean): String {
    var start = 0
    while (start < length && predicate(this[start])) {
        start += runeWidth(this, start)
    }
    return substring(start)
}

public inline fun String.takeLastWhile(predicate: (Char) -> Boolean): String {
    var start = length
    while (start > 0) {
        val head = substring(0, start)
        if (!predicate(lastChar(head))) {
            break
        }
        start -= lastRuneWidth(head)
    }
    return substring(start)
}

public inline fun String.dropLastWhile(predicate: (Char) -> Boolean): String {
    var end = length
    while (end > 0) {
        val head = substring(0, end)
        if (!predicate(lastChar(head))) {
            break
        }
        end -= lastRuneWidth(head)
    }
    return substring(0, end)
}

public inline fun String.filter(predicate: (Char) -> Boolean): String {
    val result = StringBuilder()
    for (c in this) {
        if (predicate(c)) {
            result.append(c)
        }
    }
    return result.toString()
}

public inline fun String.filterNot(predicate: (Char) -> Boolean): String {
    val result = StringBuilder()
    for (c in this) {
        if (!predicate(c)) {
            result.append(c)
        }
    }
    return result.toString()
}

/** The index given to [predicate] counts characters. */
public inline fun String.filterIndexed(predicate: (index: Int, Char) -> Boolean): String {
    val result = StringBuilder()
    var index = 0
    for (c in this) {
        if (predicate(index, c)) {
            result.append(c)
        }
        index++
    }
    return result.toString()
}

public inline fun String.onEach(action: (Char) -> Unit): String {
    for (c in this) {
        action(c)
    }
    return this
}

public inline fun String.onEachIndexed(action: (index: Int, Char) -> Unit): String {
    var index = 0
    for (c in this) {
        action(index, c)
        index++
    }
    return this
}

public inline fun String.partition(predicate: (Char) -> Boolean): Pair<String, String> {
    val first = StringBuilder()
    val second = StringBuilder()
    for (c in this) {
        if (predicate(c)) {
            first.append(c)
        } else {
            second.append(c)
        }
    }
    return Pair(first.toString(), second.toString())
}

/** The characters as a list: a string cannot change, so this is what Kotlin's lazy view shows. */
public inline fun String.asIterable(): Iterable<Char> = toList()

public inline fun String.asSequence(): kotlin.sequences.Sequence<Char> = toList().asSequence()

public inline fun String.withIndex(): Iterable<IndexedValue<Char>> = toList().withIndex()

public inline infix fun String.zip(other: String): List<Pair<Char, Char>> = toList().zip(other.toList())

public inline fun <V> String.zip(other: String, transform: (a: Char, b: Char) -> V): List<V> = toList().zip(other.toList(), transform)

public inline fun String.zipWithNext(): List<Pair<Char, Char>> = toList().zipWithNext()

public inline fun <R> String.zipWithNext(transform: (a: Char, b: Char) -> R): List<R> = toList().zipWithNext(transform)
