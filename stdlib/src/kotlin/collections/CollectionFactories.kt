@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.collections

import gokotlin.internal.GoIntrinsic
import gokotlin.internal.checkCapacity
import gokotlin.internal.checkInitialCapacity

// Collection literals (S2-03): the elements are the literal of the Go type. `$R` is the Go type of the result, `$T0` of the first
// type argument. A `Pair` element `a to b` of a map literal is the entry `a: b` (no Pair exists at run time; Pair values are S2-08).

@GoIntrinsic("\$R{\$0}")
public fun <T> listOf(vararg elements: T): List<T>

@GoIntrinsic("\$R{}")
public fun <T> emptyList(): List<T>

@GoIntrinsic("&[]\$T0{\$0}")
public fun <T> mutableListOf(vararg elements: T): MutableList<T>

/** An `ArrayList` is a `MutableList` (the typealias below), so this is [mutableListOf] (P-258). */
@GoIntrinsic("&[]\$T0{\$0}")
public fun <T> arrayListOf(vararg elements: T): MutableList<T>

@GoIntrinsic("\$R{\$0: {}}")
public fun <T> setOf(vararg elements: T): Set<T>

@GoIntrinsic("\$R{}")
public fun <T> emptySet(): Set<T>

@GoIntrinsic("\$R{\$0: {}}")
public fun <T> mutableSetOf(vararg elements: T): MutableSet<T>

/** A set is a Go map: `HashSet` is the same set as `mutableSetOf`, with the order of a Go map (Q197: sort what you print; P-116). */
@GoIntrinsic("\$R{\$0: {}}")
public fun <T> hashSetOf(vararg elements: T): MutableSet<T>

/** The set of [element], or none when it is `null` (P-876). */
public inline fun <T : Any> setOfNotNull(element: T?): Set<T> = if (element != null) setOf(element!!) else emptySet()

/** The elements that are not `null` (P-497). */
public inline fun <T : Any> setOfNotNull(vararg elements: T?): Set<T> {
    val result = mutableSetOf<T>()
    for (element in elements) {
        if (element != null) {
            result.add(element!!)
        }
    }
    return result
}

@GoIntrinsic("\$R{\$0}")
public fun <K, V> mapOf(vararg pairs: Pair<K, V>): Map<K, V>

@GoIntrinsic("\$R{}")
public fun <K, V> emptyMap(): Map<K, V>

@GoIntrinsic("\$R{\$0}")
public fun <K, V> mutableMapOf(vararg pairs: Pair<K, V>): MutableMap<K, V>

/** A `HashMap` is a Go map, as `mutableMapOf` (Q197). */
@GoIntrinsic("\$R{\$0}")
public fun <K, V> hashMapOf(vararg pairs: Pair<K, V>): MutableMap<K, V>

/** The value of [key]; a missing key throws `NoSuchElementException` ("Key k is missing in the map.") as in Kotlin (P-10, Q63). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.GetValue(\$0, \$1)")
public fun <K, V> Map<K, V>.getValue(key: K): V

/** `List(size) { index -> element }` (P-123, Q479): the function of the same name as the interface, as in Kotlin. */
public inline fun <T> List(size: Int, init: (Int) -> T): List<T> {
    checkCapacity(size)
    val result = mutableListOf<T>()
    result.ensureCapacity(size)
    for (i in 0 until size) {
        result.add(init(i))
    }
    return result
}

/** `MutableList(size) { index -> element }` (P-123). */
public inline fun <T> MutableList(size: Int, init: (Int) -> T): MutableList<T> {
    checkCapacity(size)
    val result = mutableListOf<T>()
    result.ensureCapacity(size)
    for (i in 0 until size) {
        result.add(init(i))
    }
    return result
}

public inline fun <E> buildList(builderAction: MutableList<E>.() -> Unit): List<E> {
    val list = mutableListOf<E>()
    list.builderAction()
    return list
}

public inline fun <K, V> buildMap(builderAction: MutableMap<K, V>.() -> Unit): Map<K, V> {
    val map = mutableMapOf<K, V>()
    map.builderAction()
    return map
}

// Java-style names that Kotlin code uses (P-62): the Go types are the ones of `MutableList` / `MutableMap`. A `HashMap` is the plain Go map, without a stable order
// (Q197, D14); a `LinkedHashMap` is a type of its own (LinkedCollections.kt).
public typealias ArrayList<E> = MutableList<E>
public typealias HashMap<K, V> = MutableMap<K, V>
public typealias HashSet<E> = MutableSet<E>

/** The capacity is a hint (Q778): the set is empty, the Go map grows on its own. */
public inline fun <E> HashSet(initialCapacity: Int): MutableSet<E> {
    checkInitialCapacity(initialCapacity)
    return mutableSetOf()
}

@GoIntrinsic("\$R{}")
public fun <E> HashSet(): MutableSet<E>

public inline fun <E> HashSet(elements: Collection<E>): MutableSet<E> {
    val result = mutableSetOf<E>()
    for (x in elements) {
        result.add(x)
    }
    return result
}

public inline fun <E> HashSet(elements: LinkedCollection<E>): MutableSet<E> = elements.toMutableSet()

@GoIntrinsic("&[]\$T0{}")
public fun <E> ArrayList(): MutableList<E>

/** The capacity is a hint: the list is empty, with room for [initialCapacity] elements. */
public inline fun <E> ArrayList(initialCapacity: Int): MutableList<E> {
    checkCapacity(initialCapacity)
    val result = mutableListOf<E>()
    result.ensureCapacity(initialCapacity)
    return result
}

/** A new list of the elements, in order: a copy of the slice as `toMutableList()` (P-197). */
@GoIntrinsic("&append([]\$T0{}, \$0...)")
public fun <E> ArrayList(elements: Collection<E>): MutableList<E>

/** A new list of the elements of a set (a Go map, so in the random order of a Go map walk, Q197). */
public inline fun <E> ArrayList(elements: Set<E>): MutableList<E> {
    val result = mutableListOf<E>()
    result.ensureCapacity(elements.size)
    for (x in elements) {
        result.add(x)
    }
    return result
}

/** The elements of a [LinkedHashSet] or of a view of a [LinkedHashMap], in its order. */
public inline fun <E> ArrayList(elements: LinkedCollection<E>): MutableList<E> = elements.toMutableList()

/** The capacity is a hint (Q778): the map is empty, the Go map grows on its own. */
public inline fun <K, V> HashMap(initialCapacity: Int): MutableMap<K, V> {
    checkInitialCapacity(initialCapacity)
    return mutableMapOf()
}

@GoIntrinsic("\$R{}")
public fun <K, V> HashMap(): MutableMap<K, V>

/** A new map of the entries of [original] (P-335, MK-16): `maps.Clone`, a shallow copy; the Go map walk order is random (Q197), as for the original. */
@GoIntrinsic("maps.Clone(\$0)")
public fun <K, V> HashMap(original: Map<K, V>): MutableMap<K, V>

public inline fun <K, V> HashMap(original: LinkedHashMap<K, V>): MutableMap<K, V> = original.toMutableMap()

/** An empty array of [T] (P-335, MK-14): `[]T{}`. */
@GoIntrinsic("\$R{}")
public fun <T> emptyArray(): Array<T>
