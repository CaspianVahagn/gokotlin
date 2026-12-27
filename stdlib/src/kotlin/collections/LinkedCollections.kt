@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin.collections

import gokotlin.internal.GoIntrinsic
import gokotlin.internal.checkInitialCapacity
import kotlin.contracts.contract

// `LinkedHashMap` and `LinkedHashSet` (P-506, ADR-0060) keep insertion order. They are types of rt (`*rt.LinkedMap[K, V]`, `*rt.LinkedSet[E]`; `*rt.HashMap` / `*rt.HashSet`
// for keys that Kotlin compares by an `equals` of their own, ADR-0043) and no `Map` / `Set`, which are Go maps without an order: such a one is a copy
// (`toMap()`, `toMutableMap()`, `toSet()`). The Go form of each member is in codegen/HashedCollections.kt.

/**
 * What a `Map` and a `LinkedHashMap` have in common, only for the functions of the stdlib that work for both: one inline body (ADR-0064), which the compiler makes for
 * the type of the argument (lower/LikeReceivers.kt). It has no Go type, so no variable, parameter or property of a program can have it.
 */
public interface MapLike<K, out V> {
    public val size: Int
    public fun isEmpty(): Boolean
    public fun containsKey(key: K): Boolean
    public fun getOrDefault(key: K, defaultValue: @UnsafeVariance V): V
    public operator fun get(key: K): V?
    public val keys: Iterable<K>
    public val values: Iterable<V>
    public val entries: Iterable<Map.Entry<K, V>>
}

/** What a `MutableMap` and a `LinkedHashMap` have in common, see [MapLike]. */
public interface MutableMapLike<K, V> : MapLike<K, V> {
    public fun put(key: K, value: V): V?
    public fun remove(key: K): V?
    public fun clear()
}

/** What a `Set` and a `LinkedHashSet` have in common, see [MapLike]. */
public interface SetLike<out E> : Iterable<E> {
    public val size: Int
    public fun isEmpty(): Boolean
    public operator fun contains(element: @UnsafeVariance E): Boolean
}

/** What a `MutableSet` and a `LinkedHashSet` have in common, see [MapLike]. */
public interface MutableSetLike<E> : SetLike<E>, MutableIterable<E> {
    public fun add(element: E): Boolean
    public fun remove(element: E): Boolean
    public fun clear()
}

/** What a `LinkedHashSet` and the `keys`, `values` and `entries` of a `LinkedHashMap` have in common: in Kotlin each is a `Collection`, which is a Go slice here. */
public interface LinkedCollection<out E> : Iterable<E> {
    public val size: Int
    public fun isEmpty(): Boolean
    public operator fun contains(element: @UnsafeVariance E): Boolean
}

public interface LinkedHashMap<K, V> : MutableMapLike<K, V> {
    @get:GoIntrinsic("\$0.Len()")
    public override val size: Int

    @GoIntrinsic("\$0.Len() == 0")
    public override fun isEmpty(): Boolean

    @GoIntrinsic("\$0.Has(\$1)")
    public override fun containsKey(key: K): Boolean

    @GoIntrinsic("\$0.GetOrDefault(\$1, \$2)")
    public override fun getOrDefault(key: K, defaultValue: V): V

    @GoIntrinsic("\$0.Lookup(\$1)", refTarget = "\$0.GetRef(\$1)")
    public override operator fun get(key: K): V?

    /** The keys as a view: it sees a later change of the map, and removing from it changes the map. */
    @get:GoIntrinsic("\$0.KeyView()")
    public override val keys: LinkedKeys<K>

    /** The values as a view, in the order of the keys. */
    @get:GoIntrinsic("\$0.ValueView()")
    public override val values: LinkedValues<V>

    /** The entries as a view; an entry is a copy of its key and value. */
    @get:GoIntrinsic("\$0.EntryView()")
    public override val entries: LinkedEntries<Map.Entry<K, V>>

    @GoIntrinsic("\$0.Put(\$1, \$2)", statement = true)
    public override fun put(key: K, value: V): V?

    @GoIntrinsic("\$0.Remove(\$1)", statement = true)
    public override fun remove(key: K): V?

    @GoIntrinsic("\$0.Clear()", statement = true)
    public override fun clear()
}

public interface LinkedHashSet<E> : MutableSetLike<E>, LinkedCollection<E> {
    @get:GoIntrinsic("\$0.Len()")
    public override val size: Int

    @GoIntrinsic("\$0.Len() == 0")
    public override fun isEmpty(): Boolean

    @GoIntrinsic("\$0.Has(\$1)")
    public override operator fun contains(element: E): Boolean

    @GoIntrinsic("\$0.Add(\$1)")
    public override fun add(element: E): Boolean

    @GoIntrinsic("\$0.Remove(\$1)")
    public override fun remove(element: E): Boolean

    @GoIntrinsic("\$0.Clear()", statement = true)
    public override fun clear()

    @GoIntrinsic("\$0.Cursor()")
    public override operator fun iterator(): MutableIterator<E>
}

/** The keys of a [LinkedHashMap] (`rt.LinkedView[K]`): a set that is a view of the map. */
public interface LinkedKeys<K> : MutableSetLike<K>, LinkedCollection<K> {
    @get:GoIntrinsic("\$0.Len()")
    public override val size: Int

    @GoIntrinsic("\$0.Len() == 0")
    public override fun isEmpty(): Boolean

    @GoIntrinsic("\$0.Has(\$1)")
    public override operator fun contains(element: K): Boolean

    /** Throws `UnsupportedOperationException`: a key has a value. */
    @GoIntrinsic("\$0.Add(\$1)")
    public override fun add(element: K): Boolean

    @GoIntrinsic("\$0.Remove(\$1)")
    public override fun remove(element: K): Boolean

    @GoIntrinsic("\$0.Clear()", statement = true)
    public override fun clear()

    @GoIntrinsic("\$0.Cursor()")
    public override operator fun iterator(): MutableIterator<K>
}

/** The values or the entries of a [LinkedHashMap] (`rt.LinkedView[E]`): a view of the map. */
public interface LinkedValues<E> : MutableIterable<E>, LinkedCollection<E> {
    @get:GoIntrinsic("\$0.Len()")
    public override val size: Int

    @GoIntrinsic("\$0.Len() == 0")
    public override fun isEmpty(): Boolean

    @GoIntrinsic("\$0.Has(\$1)")
    public override operator fun contains(element: E): Boolean

    /** Removes the first entry with the value (or the entry); true when there was one. */
    @GoIntrinsic("\$0.Remove(\$1)")
    public fun remove(element: E): Boolean

    @GoIntrinsic("\$0.Clear()", statement = true)
    public fun clear()

    @GoIntrinsic("\$0.Cursor()")
    public override operator fun iterator(): MutableIterator<E>
}

/** The type of [LinkedHashMap.entries]: in Kotlin a `Set`, so what gives a set of the entries of a map does here too ([EntrySet], P-772). */
public interface LinkedEntries<E> : LinkedValues<E>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.LinkedMapOf[\$T0, \$T1](\$0)")
public fun <K, V> linkedMapOf(vararg pairs: Pair<K, V>): LinkedHashMap<K, V>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.LinkedSetOf[\$T0](\$0)")
public fun <T> linkedSetOf(vararg elements: T): LinkedHashSet<T>

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.LinkedMapOf[\$T0, \$T1]()")
public fun <K, V> LinkedHashMap(): LinkedHashMap<K, V>

/** The capacity is a hint: the map is empty and grows on its own. */
public inline fun <K, V> LinkedHashMap(initialCapacity: Int): LinkedHashMap<K, V> {
    checkInitialCapacity(initialCapacity)
    return linkedMapOf()
}

/** A copy of [original], in the order of its walk (the order of a `Map` is that of a Go map). */
public inline fun <K, V> LinkedHashMap(original: MapLike<K, V>): LinkedHashMap<K, V> {
    val result = linkedMapOf<K, V>()
    for ((key, value) in original) {
        result[key] = value
    }
    return result
}

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.LinkedSetOf[\$T0]()")
public fun <E> LinkedHashSet(): LinkedHashSet<E>

/** The capacity is a hint: the set is empty and grows on its own. */
public inline fun <E> LinkedHashSet(initialCapacity: Int): LinkedHashSet<E> {
    checkInitialCapacity(initialCapacity)
    return linkedSetOf()
}

/** The elements in the order of their walk; the first of equal ones is kept. */
public inline fun <E> LinkedHashSet(elements: Iterable<E>): LinkedHashSet<E> {
    val result = linkedSetOf<E>()
    for (element in elements) {
        result.add(element)
    }
    return result
}

/** `for ((k, v) in map)`; as a value, an iterator whose `remove()` removes the entry from the map. */
@GoIntrinsic("\$0.Cursor()")
public operator fun <K, V> LinkedHashMap<K, V>.iterator(): MutableIterator<Map.Entry<K, V>>

/** The walk of the bodies over a [MapLike]; the compiler takes the `iterator()` of the type of the argument. */
public operator fun <K, V> MapLike<K, V>.iterator(): Iterator<Map.Entry<K, V>>

public operator fun <K, V> MutableMapLike<K, V>.set(key: K, value: V)

@GoIntrinsic("\$0.Put(\$1, \$2)", statement = true)
public operator fun <K, V> LinkedHashMap<K, V>.set(key: K, value: V)

/** The value of [key]; a missing key throws `NoSuchElementException`. */
@GoIntrinsic("\$0.GetValue(\$1)")
public fun <K, V> LinkedHashMap<K, V>.getValue(key: K): V

// ------------------------------------------------------------ what they have as a `Collection` in Kotlin

public inline fun <E> LinkedCollection<E>.isNotEmpty(): Boolean = size > 0

public inline fun <E> LinkedCollection<E>.containsAll(elements: Iterable<E>): Boolean {
    for (element in elements) {
        if (!contains(element)) {
            return false
        }
    }
    return true
}

public inline fun <T> LinkedCollection<T>.toTypedArray(): Array<T> = toList().toTypedArray()

public inline fun LinkedCollection<Byte>.toByteArray(): ByteArray = toList().toByteArray()

public inline fun LinkedCollection<Boolean>.toBooleanArray(): BooleanArray = toList().toBooleanArray()

public inline fun LinkedCollection<Char>.toCharArray(): CharArray = toList().toCharArray()

public inline fun LinkedCollection<Short>.toShortArray(): ShortArray = toList().toShortArray()

public inline fun LinkedCollection<Int>.toIntArray(): IntArray = toList().toIntArray()

public inline fun LinkedCollection<Long>.toLongArray(): LongArray = toList().toLongArray()

public inline fun LinkedCollection<Float>.toFloatArray(): FloatArray = toList().toFloatArray()

public inline fun LinkedCollection<Double>.toDoubleArray(): DoubleArray = toList().toDoubleArray()

/** The entries of the map in its order, read when the sequence is walked. */
public inline fun <K, V> LinkedHashMap<K, V>.asSequence(): Sequence<Map.Entry<K, V>> = entries.asSequence()

/** The set, or the result of [defaultValue] when it is empty. */
@Suppress("BOUNDS_NOT_ALLOWED_IF_BOUNDED_BY_TYPE_PARAMETER")
public inline fun <C, R> C.ifEmpty(defaultValue: () -> R): R where C : LinkedHashSet<*>, C : R = if (isEmpty()) defaultValue() else this

public inline fun <E> LinkedHashSet<E>?.isNullOrEmpty(): Boolean {
    contract { returns(false) implies (this@isNullOrEmpty != null) }
    return this == null || this.isEmpty()
}

public inline fun <E> LinkedHashSet<E>?.orEmpty(): LinkedHashSet<E> = this ?: linkedSetOf()

public inline fun <K, V> LinkedHashMap<K, V>?.orEmpty(): LinkedHashMap<K, V> = this ?: linkedMapOf()

/** Removes every entry whose value (or that itself) is in [elements]; true when one was removed. */
public inline fun <E> LinkedValues<E>.removeAll(elements: Iterable<E>): Boolean {
    val gone = elements.toList()
    return removeAll { it in gone }
}

public inline fun <E> LinkedValues<E>.retainAll(elements: Iterable<E>): Boolean {
    val kept = elements.toList()
    return retainAll { it in kept }
}

/** Removes every entry for which [predicate] holds from the map; true when one was removed. */
public inline fun <E> LinkedValues<E>.removeAll(predicate: (E) -> Boolean): Boolean = removeWhere(predicate, size)

public inline fun <E> LinkedValues<E>.retainAll(predicate: (E) -> Boolean): Boolean = removeWhere({ !predicate(it) }, size)

@PublishedApi
internal inline fun <E> LinkedValues<E>.removeWhere(predicate: (E) -> Boolean, before: Int): Boolean {
    val iterator = iterator()
    while (iterator.hasNext()) {
        if (predicate(iterator.next())) {
            iterator.remove()
        }
    }
    return size < before
}

// ------------------------------------------------------------ into another map

/** Puts the entries into [destination]: `m.toMap(linkedMapOf())` is a copy that keeps the order. */
public inline fun <K, V, M : MutableMapLike<in K, in V>> MapLike<out K, V>.toMap(destination: M): M {
    for ((key, value) in this) {
        destination[key] = value
    }
    return destination
}

public inline fun <K, V, M : MutableMapLike<in K, in V>> MapLike<out K, V>.filterTo(destination: M, predicate: (Map.Entry<K, V>) -> Boolean): M {
    for ((key, value) in this) {
        if (predicate(mapEntry(key, value))) {
            destination[key] = value
        }
    }
    return destination
}

public inline fun <K, V, R, M : MutableMapLike<in K, in R>> MapLike<out K, V>.mapValuesTo(destination: M, transform: (Map.Entry<K, V>) -> R): M {
    for ((key, value) in this) {
        destination[key] = transform(mapEntry(key, value))
    }
    return destination
}

public inline fun <K, V, R, M : MutableMapLike<in R, in V>> MapLike<out K, V>.mapKeysTo(destination: M, transform: (Map.Entry<K, V>) -> R): M {
    for ((key, value) in this) {
        destination[transform(mapEntry(key, value))] = value
    }
    return destination
}

// ------------------------------------------------------------ members of java.util, see MutableCollections.kt

@Deprecated("`replaceAll` is a member of java.util: assign the values, `for ((k, v) in map) map[k] = ...`", level = DeprecationLevel.ERROR)
public fun <K, V> LinkedHashMap<K, V>.replaceAll(function: (K, V) -> V)

@Deprecated("`merge` is a member of java.util: assign the value, `map[key] = map[key]?.let { it + value } ?: value`", level = DeprecationLevel.ERROR)
public fun <K, V> LinkedHashMap<K, V>.merge(key: K, value: V & Any, remapping: (V & Any, V & Any) -> V?): V?

@Deprecated("`compute` is a member of java.util: assign the value, `map[key] = ...`, or use `getOrPut`", level = DeprecationLevel.ERROR)
public fun <K, V> LinkedHashMap<K, V>.compute(key: K, remapping: (K, V?) -> V?): V?

@Deprecated("`computeIfAbsent` is a member of java.util: use `getOrPut`", level = DeprecationLevel.ERROR)
public fun <K, V> LinkedHashMap<K, V>.computeIfAbsent(key: K, mapping: (K) -> V): V

@Deprecated("`computeIfPresent` is a member of java.util: assign the value, `map[key]?.let { map[key] = ... }`", level = DeprecationLevel.ERROR)
public fun <K, V> LinkedHashMap<K, V>.computeIfPresent(key: K, remapping: (K, V & Any) -> V?): V?
