@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin.collections

import gokotlin.internal.GoIntrinsic

// `ArrayDeque` (P-499, ADR-0060): a ring buffer of rt (`*rt.ArrayDeque[E]`, rt/arraydeque.go) with O(1) at both ends. It is an `Iterable` with members of its own and
// no `MutableList`: a `List` of it is a copy (`toList()`). The functions of `Iterable` work for it; `==`, `toString` and `hashCode` are those of its elements in order.

public class ArrayDeque<E> private constructor(notCallable: Nothing) : Iterable<E> { // not `()`: the IDE reports a conflict with the function `ArrayDeque()`
    @get:GoIntrinsic("\$0.Len()")
    public val size: Int

    @GoIntrinsic("\$0.Len() == 0")
    public fun isEmpty(): Boolean

    @GoIntrinsic("\$0.AddFirst(\$1)")
    public fun addFirst(element: E)

    @GoIntrinsic("\$0.AddLast(\$1)")
    public fun addLast(element: E)

    @GoIntrinsic("\$0.Add(\$1)")
    public fun add(element: E): Boolean

    /** Inserts [element] before the one at [index] (0..size). */
    @GoIntrinsic("\$0.Insert(\$1, \$2)")
    public fun add(index: Int, element: E)

    @GoIntrinsic("\$0.First()")
    public fun first(): E

    @GoIntrinsic("\$0.Last()")
    public fun last(): E

    @GoIntrinsic("\$0.RemoveFirst()")
    public fun removeFirst(): E

    @GoIntrinsic("\$0.RemoveLast()")
    public fun removeLast(): E

    @GoIntrinsic("\$0.RemoveAt(\$1)")
    public fun removeAt(index: Int): E

    @GoIntrinsic("\$0.Get(\$1)")
    public operator fun get(index: Int): E

    @GoIntrinsic("\$0.Set(\$1, \$2)")
    public operator fun set(index: Int, element: E): E

    @GoIntrinsic("\$0.Clear()")
    public fun clear()

    @GoIntrinsic("\$0.Iterator()")
    public override operator fun iterator(): Iterator<E>

    @GoIntrinsic("\$0.IndexOf(\$1)")
    public fun indexOf(element: E): Int

    @GoIntrinsic("\$0.IndexOf(\$1) >= 0")
    public operator fun contains(element: E): Boolean
}

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewArrayDeque[\$T0]()")
public fun <E> ArrayDeque(): ArrayDeque<E>

/** The capacity is a hint: the deque is empty. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewArrayDequeWithCapacity[\$T0](\$0)")
public fun <E> ArrayDeque(initialCapacity: Int): ArrayDeque<E>

/** A deque of a copy of [elements]. */
public inline fun <E> ArrayDeque(elements: Collection<E>): ArrayDeque<E> {
    val result = ArrayDeque<E>(elements.size)
    for (element in elements) {
        result.addLast(element)
    }
    return result
}

public inline fun <E> ArrayDeque<E>.isNotEmpty(): Boolean = size > 0

/** The source of a `for` loop, or a range (P-877). */
public val ArrayDeque<*>.indices: kotlin.ranges.IntRange
    get() = 0..size - 1

@get:GoIntrinsic("\$0.Len() - 1")
public val ArrayDeque<*>.lastIndex: Int
    get() = size - 1

public inline fun <E> ArrayDeque<E>.firstOrNull(): E? = if (isEmpty()) null else first()

public inline fun <E> ArrayDeque<E>.lastOrNull(): E? = if (isEmpty()) null else last()

public inline fun <E> ArrayDeque<E>.removeFirstOrNull(): E? = if (isEmpty()) null else removeFirst()

public inline fun <E> ArrayDeque<E>.removeLastOrNull(): E? = if (isEmpty()) null else removeLast()

/** Removes the first element equal to [element]; true when there was one. */
public inline fun <E> ArrayDeque<E>.remove(element: E): Boolean {
    val index = indexOf(element)
    if (index >= 0) {
        removeAt(index)
    }
    return index >= 0
}

/** Adds every element of [elements] at the end; true when there was one. */
public inline fun <E> ArrayDeque<E>.addAll(elements: Iterable<E>): Boolean = dequeGrows(elements, size)

@PublishedApi
internal inline fun <E> ArrayDeque<E>.dequeGrows(elements: Iterable<E>, before: Int): Boolean {
    for (element in elements) {
        addLast(element)
    }
    return size > before
}

/** As the other `addAll`; the number of elements is read first, so a deque can be added to itself. */
public inline fun <E> ArrayDeque<E>.addAll(elements: ArrayDeque<E>): Boolean = dequeCopies(elements, elements.size)

@PublishedApi
internal inline fun <E> ArrayDeque<E>.dequeCopies(elements: ArrayDeque<E>, count: Int): Boolean {
    for (i in 0 until count) {
        addLast(elements[i])
    }
    return count > 0
}

public inline fun <E> ArrayDeque<E>.addAll(elements: Array<out E>): Boolean = dequeGrows(elements, size)

@PublishedApi
internal inline fun <E> ArrayDeque<E>.dequeGrows(elements: Array<out E>, before: Int): Boolean {
    for (element in elements) {
        addLast(element)
    }
    return size > before
}

public inline fun <E> ArrayDeque<E>.addAll(elements: Sequence<E>): Boolean = dequeGrows(elements, size)

@PublishedApi
internal inline fun <E> ArrayDeque<E>.dequeGrows(elements: Sequence<E>, before: Int): Boolean {
    for (element in elements) {
        addLast(element)
    }
    return size > before
}

public inline operator fun <E> ArrayDeque<E>.plusAssign(elements: Iterable<E>) {
    addAll(elements)
}

public inline operator fun <E> ArrayDeque<E>.plusAssign(elements: ArrayDeque<E>) {
    addAll(elements)
}

public inline operator fun <E> ArrayDeque<E>.plusAssign(elements: Array<out E>) {
    addAll(elements)
}

public inline operator fun <E> ArrayDeque<E>.plusAssign(elements: Sequence<E>) {
    addAll(elements)
}

public inline operator fun <E> ArrayDeque<E>.minusAssign(element: E) {
    remove(element)
}

/** Removes every occurrence of the elements of [gone]. */
@PublishedApi
internal inline fun <E> ArrayDeque<E>.removeAmong(gone: List<E>) {
    var i = 0
    while (i < size) {
        if (this[i] in gone) {
            removeAt(i)
        } else {
            i++
        }
    }
}

public inline operator fun <E> ArrayDeque<E>.minusAssign(elements: Iterable<E>) {
    removeAmong(elements.toList())
}

public inline operator fun <E> ArrayDeque<E>.minusAssign(elements: Array<out E>) {
    removeAmong(elements.toList())
}

public inline operator fun <E> ArrayDeque<E>.minusAssign(elements: Sequence<E>) {
    removeAmong(elements.toList())
}

public inline operator fun <E> ArrayDeque<E>.plusAssign(element: E) {
    addLast(element)
}

// P-873: `removeAll` and `retainAll`; true when the deque changed.

/** Removes every element for which [predicate] holds; it runs once for each element, in order. */
public inline fun <E> ArrayDeque<E>.removeAll(predicate: (E) -> Boolean): Boolean = dequeShrinks(size, predicate)

/** Keeps only the elements for which [predicate] holds. */
public inline fun <E> ArrayDeque<E>.retainAll(predicate: (E) -> Boolean): Boolean = dequeShrinks(size) { element -> !predicate(element) }

@PublishedApi
internal inline fun <E> ArrayDeque<E>.dequeShrinks(before: Int, predicate: (E) -> Boolean): Boolean {
    var kept = 0
    for (i in 0 until before) {
        val element = this[i]
        if (!predicate(element)) {
            this[kept] = element
            kept++
        }
    }
    while (size > kept) {
        removeLast()
    }
    return size < before
}

public inline fun <E> ArrayDeque<E>.removeAll(elements: Iterable<E>): Boolean {
    val gone = elements.toList()
    return removeAll { it in gone }
}

public inline fun <E> ArrayDeque<E>.retainAll(elements: Iterable<E>): Boolean {
    val kept = elements.toList()
    return retainAll { it in kept }
}

public inline fun <E> ArrayDeque<E>.removeAll(elements: Array<out E>): Boolean = removeAll { it in elements }

public inline fun <E> ArrayDeque<E>.retainAll(elements: Array<out E>): Boolean = retainAll { it in elements }

public inline fun <E> ArrayDeque<E>.removeAll(elements: Sequence<E>): Boolean {
    val gone = elements.toList()
    return removeAll { it in gone }
}

public inline fun <E> ArrayDeque<E>.retainAll(elements: Sequence<E>): Boolean {
    val kept = elements.toList()
    return retainAll { it in kept }
}

// P-870: an `ArrayDeque` is a `MutableList` in Kotlin, whose `asReversed()` shows later changes.
@Deprecated("a live `asReversed()` of an ArrayDeque does not exist (ADR-0060); use `reversed()` for a copy, or `for (i in d.size - 1 downTo 0)`", level = DeprecationLevel.ERROR)
public fun <E> ArrayDeque<E>.asReversed(): MutableList<E>
