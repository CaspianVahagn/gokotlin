@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin.collections

import gokotlin.internal.GoIntrinsic

// Read-only collections (S2-03, ADR-0004): `List<E>` is a Go slice `[]E`, `Set<E>` is `map[E]struct{}`, `Map<K, V>` is `map[K]V`.
// Members are interface members, so they have no body; the Go form is the template of @GoIntrinsic (`$0` is the receiver).
// A member without @GoIntrinsic (`Map.get`, which returns `V?`) is an error at the call until nullable types exist (S3-09).

public interface Iterator<out T> {
    public operator fun hasNext(): Boolean
    public operator fun next(): T
}

// P-498, P-499: the iterators of a list are cursors of rt/cursor.go.
public interface MutableIterator<out T> : Iterator<T> {
    @GoIntrinsic("\$0.Remove()")
    public fun remove()
}

public interface ListIterator<out T> : Iterator<T> {
    @GoIntrinsic("\$0.HasPrevious()")
    public fun hasPrevious(): Boolean

    @GoIntrinsic("\$0.Previous()")
    public fun previous(): T

    @GoIntrinsic("\$0.NextIndex()")
    public fun nextIndex(): Int

    @GoIntrinsic("\$0.PreviousIndex()")
    public fun previousIndex(): Int
}

public interface MutableListIterator<T> : ListIterator<T>, MutableIterator<T> {
    @GoIntrinsic("\$0.Remove()")
    public override fun remove()

    @GoIntrinsic("\$0.Set(\$1)")
    public fun set(element: T)

    @GoIntrinsic("\$0.Add(\$1)")
    public fun add(element: T)
}

@Deprecated("only the iterator of a MutableList (`iterator()`, `listIterator()`) can remove; use `removeAll { }` on the collection instead", level = DeprecationLevel.ERROR)
public fun <T> Iterator<T>.remove()

public interface Iterable<out T> {
    public operator fun iterator(): Iterator<T>
}

// `for (x in it)` over an iterator (S3-19): an iterator is its own iterator, as in the Kotlin stdlib. The Go form is the receiver itself (no copy)
@GoIntrinsic("\$0")
public operator fun <T> Iterator<T>.iterator(): Iterator<T>

public interface MutableIterable<out T> : Iterable<T>

public interface Collection<out E> : Iterable<E> {
    @get:GoIntrinsic("len(\$0)")
    public val size: Int

    @GoIntrinsic("len(\$0) == 0")
    public fun isEmpty(): Boolean

    // P-176 (GK-043): the equality of `==`; `slices.Contains` (Go's `==`) only for elements whose `==` is `equals` (Int, String, an enum, ...)
    @GoIntrinsic("slices.Contains(\$0, \$1)", equalsTarget = "`github.com/CaspianVahagn/gokotlin/rt`.ListContains(\$0, \$1)")
    public operator fun contains(element: @UnsafeVariance E): Boolean
}

public interface List<out E> : Collection<E> {
    @GoIntrinsic("\$0[\$1]")
    public operator fun get(index: Int): E

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ListIteratorOf(\$0, 0)")
    public fun listIterator(): ListIterator<E>

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ListIteratorOf(\$0, \$1)")
    public fun listIterator(index: Int): ListIterator<E>

    @GoIntrinsic("slices.Index(\$0, \$1)", equalsTarget = "`github.com/CaspianVahagn/gokotlin/rt`.ListIndexOf(\$0, \$1)")
    public fun indexOf(element: @UnsafeVariance E): Int

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.LastIndex(\$0, \$1)", equalsTarget = "`github.com/CaspianVahagn/gokotlin/rt`.ListLastIndexOf(\$0, \$1)")
    public fun lastIndexOf(element: @UnsafeVariance E): Int
}

public interface Set<out E> : Collection<E>, SetLike<E> {
    @get:GoIntrinsic("len(\$0)")
    public override val size: Int

    @GoIntrinsic("len(\$0) == 0")
    public override fun isEmpty(): Boolean

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.HasKey(\$0, \$1)")
    public override operator fun contains(element: @UnsafeVariance E): Boolean
}

public interface Map<K, out V> : MapLike<K, V> {
    @get:GoIntrinsic("len(\$0)")
    public override val size: Int

    @GoIntrinsic("len(\$0) == 0")
    public override fun isEmpty(): Boolean

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.HasKey(\$0, \$1)")
    public override fun containsKey(key: K): Boolean

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.GetOrDefault(\$0, \$1, \$2)")
    public override fun getOrDefault(key: K, defaultValue: @UnsafeVariance V): V

    // `m[k]` is `V?` (S3-09): the box of the value (`*int`) or nil, for a class reference the map's own value (nil when missing).
    // The loop `for ((k, v) in m)` is compiled by the for-loop lowering.
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Lookup(\$0, \$1)", refTarget = "\$0[\$1]")
    public override operator fun get(key: K): V?

    /** The keys as a new set (a copy, not a view); iterating it is as unordered as iterating the map. `keys.sorted()` is the keys in order. */
    @get:GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Keys(\$0)")
    public override val keys: Set<K>

    /** The values as a new list (a copy, not a view), in the unspecified order of the map. */
    @get:GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Values(\$0)")
    public override val values: Collection<V>

    /**
     * The entries as a new list (a copy, not a view), in the unspecified order of the map. Kotlin has a `Set` here: an entry is a Go struct that holds
     * a value of any type, so it cannot be a map key; `for ((k, v) in m.entries)`, `map`, `filter`, `sortedBy` work the same on the list. `==` and `hashCode()`
     * are those of a set ([EntrySet]).
     */
    @get:GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Entries(\$0)")
    public override val entries: EntrySet<Entry<K, V>>

    // The Go struct value `rt.Entry[K, V]` (S2-08): only the lambdas of `Map.filter` / `mapValues` / `mapKeys` receive one; a `for` loop has none.
    public interface Entry<out K, out V> {
        @get:GoIntrinsic("\$0.Key")
        public val key: K

        @get:GoIntrinsic("\$0.Value")
        public val value: V

        @GoIntrinsic("\$0.Key")
        public operator fun component1(): K

        @GoIntrinsic("\$0.Value")
        public operator fun component2(): V
    }
}

/**
 * The type of [Map.entries] (P-767): a list that has `==` and `hashCode()` of Kotlin's `Set` of entries, in any order. The Go type is `rt.EntrySet[K, V]`, also as a type argument
 * (`Box(m.entries)`) and where a `Collection<Map.Entry<K, V>>` is declared; where a `List` is declared it is a list.
 */
public interface EntrySet<out E> : List<E>

/** The Go struct value `rt.IndexedValue[T]` (P-129): what `xs.withIndex()` of a list yields to `map { }` / `filter { }`. */
public class IndexedValue<out T> private constructor() {
    @get:GoIntrinsic("\$0.Index")
    public val index: Int

    @get:GoIntrinsic("\$0.Value")
    public val value: T

    @GoIntrinsic("\$0.Index")
    public operator fun component1(): Int

    @GoIntrinsic("\$0.Value")
    public operator fun component2(): T
}

/** `xs.withIndex().map { }`: the list of the pairs; a `for ((i, x) in xs.withIndex())` loop never makes it (ForLoopsLowering reads the receiver). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.WithIndex(\$0)")
public fun <T> List<T>.withIndex(): List<IndexedValue<T>>

/**
 * `xs.withIndex()` of any other collection: a `for` loop and the inline functions over it (`setOf(1, 2).withIndex().map { }`) count beside the walk (ForLoopsLowering, P-497); anywhere
 * else it is a view, `rt.IndexedIterable`.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.IndexedIterable(\$0)")
public fun <T> Iterable<T>.withIndex(): Iterable<IndexedValue<T>>

/** What the iterator has not handed out yet, counted from 0 and read as the result is: `rt.IteratorWithIndex`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.IteratorWithIndex(\$0)")
public fun <T> Iterator<T>.withIndex(): Iterator<IndexedValue<T>>

/** Only meaningful as the source of a `for` loop (`for (i in xs.indices)`) or as a range. */
public val Collection<*>.indices: kotlin.ranges.IntRange
    get() = 0..size - 1

@get:GoIntrinsic("len(\$0) - 1")
public val Collection<*>.lastIndex: Int
    get() = size - 1

/** `for ((k, v) in map)`; as a value, an iterator over a copy of the entries. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.MapIterator(\$0)")
public operator fun <K, V> Map<K, V>.iterator(): Iterator<Map.Entry<K, V>>

public abstract class BooleanIterator {
    public abstract operator fun hasNext(): Boolean
    public abstract operator fun next(): Boolean
}
public abstract class CharIterator {
    public abstract operator fun hasNext(): Boolean
    public abstract operator fun next(): Char
}
/** P-166: `for (b in bytes)` over a `ByteArray` (a Go `[]byte` of a stub) is `for _, b := range bytes`. */
public abstract class ByteIterator {
    public abstract operator fun hasNext(): Boolean
    public abstract operator fun next(): Byte
}
public abstract class ShortIterator {
    public abstract operator fun hasNext(): Boolean
    public abstract operator fun next(): Short
}
public abstract class IntIterator {
    public abstract operator fun hasNext(): Boolean
    public abstract operator fun next(): Int
}
public abstract class LongIterator {
    public abstract operator fun hasNext(): Boolean
    public abstract operator fun next(): Long
}
public abstract class UIntIterator {
    public abstract operator fun hasNext(): Boolean
    public abstract operator fun next(): UInt
}
public abstract class ULongIterator {
    public abstract operator fun hasNext(): Boolean
    public abstract operator fun next(): ULong
}
public abstract class FloatIterator {
    public abstract operator fun hasNext(): Boolean
    public abstract operator fun next(): Float
}
public abstract class DoubleIterator {
    public abstract operator fun hasNext(): Boolean
    public abstract operator fun next(): Double
}
