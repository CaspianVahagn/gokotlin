@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin.collections

import gokotlin.internal.GoIntrinsic
import gokotlin.internal.getOrZero

// Mutable collections (S2-03, ADR-0004). `MutableList<E>` is `*[]E` where more than one holder can see it and a bare `[]E` for a private
// local; the templates are written for the slice (`$0`), the compiler dereferences. `into` makes a member an assignment statement
// (`xs = append(xs, v)`): its Boolean / old-value result cannot be used (see docs/open-questions.md Q63).

public interface MutableCollection<E> : Collection<E>, MutableIterable<E>

public interface MutableList<E> : List<E>, MutableCollection<E> {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.MutableListIteratorOf(&\$0, 0)")
    public override fun iterator(): MutableIterator<E>

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.MutableListIteratorOf(&\$0, 0)")
    public override fun listIterator(): MutableListIterator<E>

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.MutableListIteratorOf(&\$0, \$1)")
    public override fun listIterator(index: Int): MutableListIterator<E>

    @GoIntrinsic("append(\$0, \$1)", into = "\$0")
    public fun add(element: E): Boolean

    /** Inserts [element] before the one at [index] (0..size, else a Go panic: Kotlin throws `IndexOutOfBoundsException`, P-116). */
    @GoIntrinsic("slices.Insert(\$0, \$1, \$2)", into = "\$0")
    public fun add(index: Int, element: E)

    @GoIntrinsic("append(\$0, \$1...)", into = "\$0")
    public fun addAll(elements: Collection<E>): Boolean

    /** Inserts [elements] before the element at [index]. */
    @GoIntrinsic("slices.Insert(\$0, \$1, \$2...)", into = "\$0")
    public fun addAll(index: Int, elements: Collection<E>): Boolean

    @GoIntrinsic("\$2", into = "\$0[\$1]")
    public operator fun set(index: Int, element: E): E

    @GoIntrinsic("slices.Delete(\$0, \$1, \$1 + 1)", into = "\$0")
    public fun removeAt(index: Int): E

    /** Empties the list and keeps its capacity. The elements are zeroed (`slices.Delete`), so that nothing they point to stays alive (P-477). */
    @GoIntrinsic("slices.Delete(\$0, 0, len(\$0))", into = "\$0", scalarTarget = "\$0[:0]")
    public fun clear()
}

public interface MutableSet<E> : Set<E>, MutableCollection<E>, MutableSetLike<E> {
    @GoIntrinsic("struct{}{}", into = "\$0[\$1]")
    public override fun add(element: E): Boolean

    @GoIntrinsic("delete(\$0, \$1)", statement = true)
    public override fun remove(element: E): Boolean

    @GoIntrinsic("clear(\$0)", statement = true)
    public override fun clear()
}

// P-318 (RW-06): `addAll` / `removeAll` / `retainAll` of a set are loops over the Go map; true when the set changed (P-496, Q780). A set only grows by an add and only
// shrinks by a remove, so its size before and after says it. The size before is a parameter of the loop: where the result is not used, the comparison is dropped
// (ReturnableBlocks) and with it this unread argument.

/** Adds every element of [elements] to the set; true when one was new. */
public inline fun <E> MutableSetLike<E>.addAll(elements: Collection<E>): Boolean = addGrows(elements, size)

@PublishedApi
internal inline fun <E> MutableSetLike<E>.addGrows(elements: Collection<E>, before: Int): Boolean {
    for (x in elements) {
        add(x)
    }
    return size > before
}

/** Removes every element of [elements] from the set; true when one was removed. */
public inline fun <E> MutableSetLike<E>.removeAll(elements: Collection<E>): Boolean = removeShrinks(elements, size)

@PublishedApi
internal inline fun <E> MutableSetLike<E>.removeShrinks(elements: Collection<E>, before: Int): Boolean {
    for (x in elements) {
        remove(x)
    }
    return size < before
}

/** Keeps only the elements of the set that are in [elements]; true when one was removed. */
public inline fun <E> MutableSetLike<E>.retainAll(elements: Collection<E>): Boolean = retainShrinks(elements, size)

@PublishedApi
internal inline fun <E> MutableSetLike<E>.retainShrinks(elements: Collection<E>, before: Int): Boolean {
    val keep = HashSet(elements)
    for (x in this) {
        if (x !in keep) {
            remove(x)
        }
    }
    return size < before
}

/** Of any other `Iterable`, which is read first: it may be a view of this set. */
public inline fun <E> MutableSetLike<E>.removeAll(elements: Iterable<E>): Boolean = removeShrinks(elements.toList(), size)

public inline fun <E> MutableSetLike<E>.retainAll(elements: Iterable<E>): Boolean = retainShrinks(elements.toMutableSet(), size)

/** Of a sequence, which is walked first, once (P-873). */
public inline fun <E> MutableSetLike<E>.removeAll(elements: Sequence<E>): Boolean = removeShrinks(elements.toList(), size)

public inline fun <E> MutableSetLike<E>.retainAll(elements: Sequence<E>): Boolean = retainShrinks(elements.toMutableSet(), size)

/** Removes every element of [elements] (an array, a `vararg`) from the set; true when one was removed. */
public inline fun <E> MutableSetLike<E>.removeAll(elements: Array<out E>): Boolean = removeShrinks(elements, size)

@PublishedApi
internal inline fun <E> MutableSetLike<E>.removeShrinks(elements: Array<out E>, before: Int): Boolean {
    for (x in elements) {
        remove(x)
    }
    return size < before
}

/** Keeps only the elements of the set that are in [elements] (an array, a `vararg`); true when one was removed. */
public inline fun <E> MutableSetLike<E>.retainAll(elements: Array<out E>): Boolean = retainShrinks(elements, size)

@PublishedApi
internal inline fun <E> MutableSetLike<E>.retainShrinks(elements: Array<out E>, before: Int): Boolean {
    for (x in this) {
        if (x !in elements) {
            remove(x)
        }
    }
    return size < before
}

public interface MutableMap<K, V> : Map<K, V>, MutableMapLike<K, V> {
    @GoIntrinsic("\$2", into = "\$0[\$1]")
    public override fun put(key: K, value: V): V?

    @GoIntrinsic("delete(\$0, \$1)", statement = true)
    public override fun remove(key: K): V?

    @GoIntrinsic("clear(\$0)", statement = true)
    public override fun clear()

    public interface MutableEntry<K, V> : Map.Entry<K, V>
}

@GoIntrinsic("\$2", into = "\$0[\$1]")
public operator fun <K, V> MutableMap<K, V>.set(key: K, value: V)

/** `m.putAll(other)` (P-497): the entries of [from] win on a shared key. */
public inline fun <K, V> MutableMapLike<in K, in V>.putAll(from: MapLike<out K, V>) {
    for ((key, value) in from) {
        this[key] = value
    }
}

/** `m += k to v` on a `val` (P-497): `m[k] = v`. A `var` of a read-only map keeps `plus`. `in K, in V` as in Kotlin: [K] and [V] are the types of the pair, which the map may widen (P-882). */
public inline operator fun <K, V> MutableMapLike<in K, in V>.plusAssign(pair: Pair<K, V>) {
    this[pair.first] = pair.second
}

public inline operator fun <K, V> MutableMapLike<in K, in V>.plusAssign(map: MapLike<K, V>) {
    putAll(map)
}

/** `list.remove(x)`: the first element equal to [element] by `==` (P-176). Written over `indexOf` / `removeAt`, no Go function exists. */
public inline fun <E> MutableList<E>.remove(element: E): Boolean {
    val index = indexOf(element)
    if (index >= 0) removeAt(index)
    return index >= 0
}

/** `slices.DeleteFunc`: the elements for which [predicate] holds are removed in place; it runs once per element, in order. */
@GoIntrinsic("slices.DeleteFunc(\$0, \$1)", into = "\$0")
@PublishedApi
internal fun <E> MutableList<E>.deleteWhere(predicate: (E) -> Boolean)

/** Removes every element for which [predicate] holds; true when one was removed (MQ-003). */
public inline fun <E> MutableList<E>.removeAll(noinline predicate: (E) -> Boolean): Boolean = deleteShrinks(size, predicate)

/** Keeps only the elements for which [predicate] holds; true when one was removed. */
public inline fun <E> MutableList<E>.retainAll(crossinline predicate: (E) -> Boolean): Boolean = deleteShrinks(size) { element -> !predicate(element) }

// the size before is a parameter: where the result is not used, its comparison is dropped (ReturnableBlocks) and with it this unread argument
@PublishedApi
internal inline fun <E> MutableList<E>.deleteShrinks(before: Int, noinline predicate: (E) -> Boolean): Boolean {
    deleteWhere(predicate)
    return size < before
}

/** `m.getOrPut(k) { v }`: the value of [key]; when the key is missing **or its value is null**, [defaultValue] is put first (Kotlin, P-467). */
public inline fun <K, V> MutableMapLike<K, V>.getOrPut(key: K, defaultValue: () -> V): V {
    if (this[key] == null) {
        this[key] = defaultValue()
    }
    return getOrZero(key)
}

/** As the other `getOrPut`, chosen for values that are never null: the test is for the key alone (`if _, ok := m[k]; !ok`), which needs no look at the value. */
public inline fun <K, V : Any> MutableMapLike<K, V>.getOrPut(key: K, defaultValue: () -> V): V {
    if (!containsKey(key)) {
        this[key] = defaultValue()
    }
    return getOrZero(key)
}

/** `m.putIfAbsent(k, v)` (P-395): the current value when the key is present with a non-null value, else puts [value] and returns null (Kotlin/JVM). */
public inline fun <K, V> MutableMapLike<K, V>.putIfAbsent(key: K, value: V): V? {
    val current = this[key]
    if (current == null) {
        this[key] = value
    }
    return current
}

/** `ms += x` on a `val` list (Q434, P-129): `ms.add(x)`. A `var` of a read-only list keeps `plus`. */
public inline operator fun <E> MutableList<E>.plusAssign(element: E) {
    add(element)
}

public inline operator fun <E> MutableList<E>.plusAssign(elements: Collection<E>) {
    addAll(elements)
}

public inline operator fun <E> MutableList<E>.plusAssign(elements: Iterable<E>) {
    addAll(elements)
}

public inline operator fun <E> MutableList<E>.plusAssign(elements: Sequence<E>) {
    addAll(elements)
}

/** `list -= elements`: every occurrence is removed (`removeAll`), also with the list itself as the argument. */
public inline operator fun <E> MutableList<E>.minusAssign(elements: Collection<E>) {
    removeAll(elements)
}

public inline operator fun <E> MutableList<E>.minusAssign(elements: Set<E>) {
    removeAll(elements)
}

public inline operator fun <E> MutableList<E>.minusAssign(elements: Iterable<E>) {
    val gone = elements.toList()
    removeAll { it in gone }
}

public inline operator fun <E> MutableList<E>.minusAssign(elements: Sequence<E>) {
    val gone = elements.toList()
    removeAll { it in gone }
}

/** A `Set` is a Go map and no slice, so its elements are added one by one (P-497). */
public inline operator fun <E> MutableList<E>.plusAssign(elements: Set<E>) {
    for (x in elements) {
        add(x)
    }
}

public inline operator fun <E> MutableList<E>.minusAssign(element: E) {
    remove(element)
}

public inline operator fun <E> MutableList<E>.plusAssign(elements: Array<out E>) {
    addAll(elements)
}

/** `list -= array`: every occurrence of the elements is removed (Kotlin's `removeAll`). */
public inline operator fun <E> MutableList<E>.minusAssign(elements: Array<out E>) {
    removeAll(elements)
}

/** Removes every occurrence of the elements of [elements] (an array, a `vararg`); true when one was removed. */
public inline fun <E> MutableList<E>.removeAll(elements: Array<out E>): Boolean = removeAll { it in elements }

/** Keeps only the elements that are in [elements] (an array, a `vararg`); true when one was removed. */
public inline fun <E> MutableList<E>.retainAll(elements: Array<out E>): Boolean = retainAll { it in elements }

/** `s += x` on a `val` set (P-395): `s.add(x)`. A `var` of a read-only set keeps `plus`. */
public inline operator fun <E> MutableSetLike<E>.plusAssign(element: E) {
    add(element)
}

public inline operator fun <E> MutableSetLike<E>.plusAssign(elements: Collection<E>) {
    addAll(elements)
}

public inline operator fun <E> MutableSetLike<E>.plusAssign(elements: Iterable<E>) {
    for (x in elements) {
        add(x)
    }
}

public inline operator fun <E> MutableSetLike<E>.plusAssign(elements: Sequence<E>) {
    addAll(elements)
}

public inline operator fun <E> MutableSetLike<E>.minusAssign(elements: Collection<E>) {
    removeAll(elements)
}

public inline operator fun <E> MutableSetLike<E>.minusAssign(elements: Iterable<E>) {
    for (x in elements.toList()) {
        remove(x)
    }
}

public inline operator fun <E> MutableSetLike<E>.minusAssign(elements: Sequence<E>) {
    for (x in elements.toList()) {
        remove(x)
    }
}

/** Adds every element of [elements] to the set; true when one was new. */
public inline fun <E> MutableSetLike<E>.addAll(elements: Iterable<E>): Boolean = addGrows(elements, size)

@PublishedApi
internal inline fun <E> MutableSetLike<E>.addGrows(elements: Iterable<E>, before: Int): Boolean {
    for (x in elements) {
        add(x)
    }
    return size > before
}

public inline operator fun <E> MutableSetLike<E>.minusAssign(element: E) {
    remove(element)
}

public inline operator fun <E> MutableSetLike<E>.plusAssign(elements: Array<out E>) {
    addAll(elements)
}

public inline operator fun <E> MutableSetLike<E>.minusAssign(elements: Array<out E>) {
    for (x in elements) {
        remove(x)
    }
}

/** Sorts the list in place by [comparator], stably (`slices.SortStableFunc`, P-129). */
@GoIntrinsic("slices.SortStableFunc(\$0, \$1.Compare)", statement = true)
public fun <T> MutableList<T>.sortWith(comparator: Comparator<in T>)

// The in-place sorts of a MutableList (GK-012): the same Go calls as Array.sort (`slices.Sort`, `rt.SortInPlace` for a class with `compareTo`,
// `rt.SortInPlace` for Double / Float: NaN last) and the stable `sortStableInPlace` of sortedBy / sortedWith (Transforms.kt).

/** Sorts the list in place, in the order of `compareTo` (`slices.Sort`; a class with `compareTo` uses `rt.SortInPlace`). */
@GoIntrinsic("slices.Sort(\$0)", statement = true, unorderedTarget = "`github.com/CaspianVahagn/gokotlin/rt`.SortInPlace(\$0)")
public fun <T : Comparable<T>> MutableList<T>.sort()

/** Sorts the list in place, largest first; equal elements keep their order. */
public inline fun <T : Comparable<T>> MutableList<T>.sortDescending() {
    sortStableInPlace { a, b ->
        if (a < b) 1 else if (a > b) -1 else 0
    }
}

/** Sorts the list in place in the order of `compareTo`: NaN last, -0.0 before 0.0 (`rt.SortInPlace`; `slices.Sort` would put NaN first, P-402). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortInPlace(\$0)", statement = true)
public fun MutableList<Double>.sort()

/** Sorts the list in place, largest first, NaN first (as `Double.compareTo`, P-402); equal elements keep their order. */
public inline fun MutableList<Double>.sortDescending() {
    sortStableInPlace { a, b -> b.compareTo(a) }
}

/** As [sortBy] for a `Double` key: NaN is the largest key (P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> MutableList<T>.sortBy(crossinline selector: (T) -> Double) {
    sortStableInPlace { a, b -> selector(a).compareTo(selector(b)) }
}

/** As [sortByDescending] for a `Double` key: NaN is the largest key (P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> MutableList<T>.sortByDescending(crossinline selector: (T) -> Double) {
    sortStableInPlace { a, b -> selector(b).compareTo(selector(a)) }
}

/** Sorts the list in place in the order of `compareTo`: NaN last, -0.0 before 0.0 (`rt.SortInPlace`; `slices.Sort` would put NaN first, P-402). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortInPlace(\$0)", statement = true)
public fun MutableList<Float>.sort()

/** Sorts the list in place, largest first, NaN first (as `Float.compareTo`, P-402); equal elements keep their order. */
public inline fun MutableList<Float>.sortDescending() {
    sortStableInPlace { a, b -> b.compareTo(a) }
}

/** As [sortBy] for a `Float` key: NaN is the largest key (P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> MutableList<T>.sortBy(crossinline selector: (T) -> Float) {
    sortStableInPlace { a, b -> selector(a).compareTo(selector(b)) }
}

/** As [sortByDescending] for a `Float` key: NaN is the largest key (P-402). */
@OverloadResolutionByLambdaReturnType
public inline fun <T> MutableList<T>.sortByDescending(crossinline selector: (T) -> Float) {
    sortStableInPlace { a, b -> selector(b).compareTo(selector(a)) }
}

/** Sorts the list in place by the value of [selector], smallest first; stable (equal keys keep their order). */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> MutableList<T>.sortBy(crossinline selector: (T) -> K) {
    sortStableInPlace { a, b ->
        val x = selector(a)
        val y = selector(b)
        if (x < y) -1 else if (x > y) 1 else 0
    }
}

/** As [sortBy], with the elements of larger keys first; equal keys keep their order. */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> MutableList<T>.sortByDescending(crossinline selector: (T) -> K) {
    sortStableInPlace { a, b ->
        val x = selector(a)
        val y = selector(b)
        if (x > y) -1 else if (x < y) 1 else 0
    }
}

/** As [sortBy] for a key that may be null (P-502): null is the smallest key. */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> MutableList<T>.sortBy(crossinline selector: (T) -> K?) {
    sortStableInPlace { a, b -> compareValues(selector(a), selector(b)) }
}

/** As [sortByDescending] for a key that may be null (P-502): null is the smallest key. */
@OverloadResolutionByLambdaReturnType
public inline fun <T, K : Comparable<K>> MutableList<T>.sortByDescending(crossinline selector: (T) -> K?) {
    sortStableInPlace { a, b -> compareValues(selector(b), selector(a)) }
}

// P-335 (MK-25): `addAll` of an array, a loop of `add` calls; it returns Unit, not Kotlin's Boolean. As in Kotlin there is one
// `Array<out E>` form: a second, invariant `addAll(Array<E>)` made `buildList { addAll(outArray) }` infer a captured `out` element type, an error (Q852).
// P-337 (MK-35): when the array's element type is the list's own (the same Go slice type), the compiler calls [appendArray] instead, one Go `append`
// (`*l = append(*l, arr...)`); an array of a subtype (`Array<Circle>` into a `MutableList<Shape>`, another Go slice type) keeps the loop, which converts
// each element.

/** The one-`append` form of `addAll(array)`, for an array of the list's own element type. Hidden: the compiler calls it (P-337, Q852). */
@Deprecated("the compiler calls this for addAll(array)", level = DeprecationLevel.HIDDEN)
@GoIntrinsic("append(\$0, \$1...)", into = "\$0")
public fun <E> MutableList<E>.appendArray(elements: Array<out E>): Boolean

/** Appends every element of [elements] to the list; true when there was one. */
public inline fun <E> MutableList<E>.addAll(elements: Array<out E>): Boolean = appendGrows(elements, size)

@PublishedApi
internal inline fun <E> MutableList<E>.appendGrows(elements: Array<out E>, before: Int): Boolean {
    for (x in elements) {
        add(x)
    }
    return size > before
}

/** The `addAll(index, set)` of the dialect: the compiler calls it for a `Set` argument (P-560), a Go map that one `slices.Insert` cannot spread. */
@PublishedApi
internal inline fun <E> MutableList<E>.insertAll(index: Int, elements: Iterable<E>): Boolean = addAll(index, elements.toList())

/** Adds every element of [elements] to the set; true when one was new. */
public inline fun <E> MutableSetLike<E>.addAll(elements: Array<out E>): Boolean = addGrows(elements, size)

@PublishedApi
internal inline fun <E> MutableSetLike<E>.addGrows(elements: Array<out E>, before: Int): Boolean {
    for (x in elements) {
        add(x)
    }
    return size > before
}

// ------------------------------------------------------------ changing calls (P-499)

/** Removes the first element; `NoSuchElementException` when there is none. Each call moves the rest: an `ArrayDeque` removes in constant time. */
public inline fun <E> MutableList<E>.removeFirst(): E {
    if (isEmpty()) {
        panicEmptyCollection("List is empty.")
    }
    val first = this[0]
    removeAt(0)
    return first
}

public inline fun <E> MutableList<E>.removeLast(): E {
    if (isEmpty()) {
        panicEmptyCollection("List is empty.")
    }
    val last = this[size - 1]
    removeAt(size - 1)
    return last
}

public inline fun <E> MutableList<E>.removeFirstOrNull(): E? {
    var first: E? = null
    if (!isEmpty()) {
        first = this[0]
        removeAt(0)
    }
    return first
}

public inline fun <E> MutableList<E>.removeLastOrNull(): E? {
    var last: E? = null
    if (!isEmpty()) {
        last = this[size - 1]
        removeAt(size - 1)
    }
    return last
}

/** Removes every occurrence of the elements of [elements]; true when one was removed. */
public inline fun <E> MutableList<E>.removeAll(elements: Collection<E>): Boolean {
    val gone = elements.toList()
    return removeAll { it in gone }
}

public inline fun <E> MutableList<E>.removeAll(elements: Set<E>): Boolean = removeAll { it in elements }

public inline fun <E> MutableList<E>.removeAll(elements: Iterable<E>): Boolean = removeAll(elements.toList())

public inline fun <E> MutableList<E>.retainAll(elements: Iterable<E>): Boolean = retainAll(elements.toList())

/** Keeps only the elements that are in [elements]; true when one was removed. */
public inline fun <E> MutableList<E>.retainAll(elements: Collection<E>): Boolean {
    val kept = elements.toList()
    return retainAll { it in kept }
}

public inline fun <E> MutableList<E>.retainAll(elements: Set<E>): Boolean = retainAll { it in elements }

/** Of a sequence, which is walked first, once (P-873): it may read this list. */
public inline fun <E> MutableList<E>.removeAll(elements: Sequence<E>): Boolean {
    val gone = elements.toList()
    return removeAll { it in gone }
}

public inline fun <E> MutableList<E>.retainAll(elements: Sequence<E>): Boolean {
    val kept = elements.toList()
    return retainAll { it in kept }
}

@GoIntrinsic("slices.Reverse(\$0)", statement = true)
public fun <E> MutableList<E>.reverse()

/** Sets every element to [value]. */
public inline fun <E> MutableList<E>.fill(value: E) {
    for (i in 0 until size) {
        this[i] = value
    }
}

/** Appends the elements of a sequence; true when there was one. */
public inline fun <E> MutableList<E>.addAll(elements: Sequence<E>): Boolean = appendGrows(elements, size)

@PublishedApi
internal inline fun <E> MutableList<E>.appendGrows(elements: Sequence<E>, before: Int): Boolean {
    for (x in elements) {
        add(x)
    }
    return size > before
}

public inline fun <E> MutableList<E>.addAll(elements: Iterable<E>): Boolean = appendGrows(elements, size)

@PublishedApi
internal inline fun <E> MutableList<E>.appendGrows(elements: Iterable<E>, before: Int): Boolean {
    for (x in elements) {
        add(x)
    }
    return size > before
}

public inline fun <E> MutableSetLike<E>.addAll(elements: Sequence<E>): Boolean = addGrows(elements, size)

@PublishedApi
internal inline fun <E> MutableSetLike<E>.addGrows(elements: Sequence<E>, before: Int): Boolean {
    for (x in elements) {
        add(x)
    }
    return size > before
}

/** Removes every element for which [predicate] holds; true when one was removed. A Go map may be changed while it is walked. */
public inline fun <E> MutableSetLike<E>.removeAll(predicate: (E) -> Boolean): Boolean = removeWhere(predicate, size)

@PublishedApi
internal inline fun <E> MutableSetLike<E>.removeWhere(predicate: (E) -> Boolean, before: Int): Boolean {
    for (x in this) {
        if (predicate(x)) {
            remove(x)
        }
    }
    return size < before
}

public inline fun <E> MutableSetLike<E>.retainAll(predicate: (E) -> Boolean): Boolean = removeWhere({ !predicate(it) }, size)

/** `m -= k` on a `val`: `m.remove(k)`. */
public inline operator fun <K, V> MutableMapLike<K, V>.minusAssign(key: K) {
    remove(key)
}

public inline operator fun <K, V> MutableMapLike<K, V>.minusAssign(keys: Collection<K>) {
    for (key in keys) {
        remove(key)
    }
}

/** An argument that is no collection is read first, as Kotlin does: it may read this map. */
public inline operator fun <K, V> MutableMapLike<K, V>.minusAssign(keys: Iterable<K>) {
    for (key in keys.toList()) {
        remove(key)
    }
}

public inline operator fun <K, V> MutableMapLike<K, V>.minusAssign(keys: Array<out K>) {
    for (key in keys) {
        remove(key)
    }
}

public inline operator fun <K, V> MutableMapLike<K, V>.minusAssign(keys: Sequence<K>) {
    for (key in keys.toList()) {
        remove(key)
    }
}

public inline operator fun <K, V> MutableMapLike<in K, in V>.plusAssign(pairs: Iterable<Pair<K, V>>) {
    putAll(pairs)
}

public inline operator fun <K, V> MutableMapLike<in K, in V>.plusAssign(pairs: Array<out Pair<K, V>>) {
    putAll(pairs)
}

public inline operator fun <K, V> MutableMapLike<in K, in V>.plusAssign(pairs: Sequence<Pair<K, V>>) {
    putAll(pairs)
}

/** The pairs are put in order: the last one of a key wins. */
public inline fun <K, V> MutableMapLike<in K, in V>.putAll(pairs: Iterable<Pair<K, V>>) {
    for (pair in pairs) {
        this[pair.first] = pair.second
    }
}

public inline fun <K, V> MutableMapLike<in K, in V>.putAll(pairs: Array<out Pair<K, V>>) {
    for (pair in pairs) {
        this[pair.first] = pair.second
    }
}

public inline fun <K, V> MutableMapLike<in K, in V>.putAll(pairs: Sequence<Pair<K, V>>) {
    for (pair in pairs) {
        this[pair.first] = pair.second
    }
}

public inline fun <E> buildSet(builderAction: MutableSet<E>.() -> Unit): Set<E> {
    val set = mutableSetOf<E>()
    set.builderAction()
    return set
}

// ------------------------------------------------------------ what does not exist: each call names the way out

@Deprecated("`removeIf` is a member of java.util: use `removeAll { }`", level = DeprecationLevel.ERROR)
public fun <E> Collection<E>.removeIf(predicate: (E) -> Boolean): Boolean

@Deprecated("`replaceAll` is a member of java.util: assign the elements, `for (i in list.indices) list[i] = ...`", level = DeprecationLevel.ERROR)
public fun <E> MutableList<E>.replaceAll(operator: (E) -> E)

@Deprecated("`replaceAll` is a member of java.util: assign the values, `for ((k, v) in map) map[k] = ...`", level = DeprecationLevel.ERROR)
public fun <K, V> MutableMap<K, V>.replaceAll(function: (K, V) -> V)

@Deprecated("`merge` is a member of java.util: assign the value, `map[key] = map[key]?.let { it + value } ?: value`", level = DeprecationLevel.ERROR)
public fun <K, V> MutableMap<K, V>.merge(key: K, value: V & Any, remapping: (V & Any, V & Any) -> V?): V?

@Deprecated("`compute` is a member of java.util: assign the value, `map[key] = ...`, or use `getOrPut`", level = DeprecationLevel.ERROR)
public fun <K, V> MutableMap<K, V>.compute(key: K, remapping: (K, V?) -> V?): V?

@Deprecated("`computeIfAbsent` is a member of java.util: use `getOrPut`", level = DeprecationLevel.ERROR)
public fun <K, V> MutableMap<K, V>.computeIfAbsent(key: K, mapping: (K) -> V): V

@Deprecated("`computeIfPresent` is a member of java.util: assign the value, `map[key]?.let { map[key] = ... }`", level = DeprecationLevel.ERROR)
public fun <K, V> MutableMap<K, V>.computeIfPresent(key: K, remapping: (K, V & Any) -> V?): V?

@Deprecated("a `List` cannot be changed, and `subList` gives one: remove from the MutableList itself (`removeAt`, `removeAll { }`)", level = DeprecationLevel.ERROR)
public fun <E> List<E>.clear()

@kotlin.internal.LowPriorityInOverloadResolution // not before that of a set
@Deprecated("this collection is read-only; `keys`, `values` and `entries` of a map are copies (ADR-0004): use `map.remove(key)`", level = DeprecationLevel.ERROR)
public fun <E> Collection<E>.removeAll(predicate: (E) -> Boolean): Boolean

@Deprecated("an entry is a copy (ADR-0004): write `map[key] = value`", level = DeprecationLevel.ERROR)
public fun <K, V> Map.Entry<K, V>.setValue(newValue: V): V
