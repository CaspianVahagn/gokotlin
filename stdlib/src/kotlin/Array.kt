@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin

import gokotlin.internal.GoIntrinsic
import kotlin.collections.*

// Arrays are Go slices (S1-06): `Array<T>` is `[]T`, `IntArray` is `[]int`. S2-03 adds `iterator()` (only a `for` loop uses it, the
// loop lowering turns it into `for _, x := range a`), `indices` and the sized constructors `IntArray(n)`; the rest of the array API
// (`copyOf`, `fill`, ...) is not there yet (Q53).

public class Array<T> private constructor() {
    public val size: Int
    public operator fun get(index: Int): T
    public operator fun set(index: Int, value: T)
    public operator fun iterator(): Iterator<T>
}

public class BooleanArray {
    public val size: Int
    public operator fun get(index: Int): Boolean
    public operator fun set(index: Int, value: Boolean)
    public operator fun iterator(): BooleanIterator
    @GoIntrinsic("make(\$R, \$0)")
    public constructor(size: Int)
}

public class CharArray {
    public val size: Int
    public operator fun get(index: Int): Char
    public operator fun set(index: Int, value: Char)
    public operator fun iterator(): CharIterator
    @GoIntrinsic("make(\$R, \$0)")
    public constructor(size: Int)
}

public class ByteArray {
    public val size: Int
    public operator fun get(index: Int): Byte
    public operator fun set(index: Int, value: Byte)
    public operator fun iterator(): ByteIterator
    @GoIntrinsic("make(\$R, \$0)")
    public constructor(size: Int)
}

public class ShortArray {
    public val size: Int
    public operator fun get(index: Int): Short
    public operator fun set(index: Int, value: Short)
    public operator fun iterator(): ShortIterator
    @GoIntrinsic("make(\$R, \$0)")
    public constructor(size: Int)
}

public class IntArray {
    public val size: Int
    public operator fun get(index: Int): Int
    public operator fun set(index: Int, value: Int)
    public operator fun iterator(): IntIterator
    @GoIntrinsic("make(\$R, \$0)")
    public constructor(size: Int)
}

public class LongArray {
    public val size: Int
    public operator fun get(index: Int): Long
    public operator fun set(index: Int, value: Long)
    public operator fun iterator(): LongIterator
    @GoIntrinsic("make(\$R, \$0)")
    public constructor(size: Int)
}

public class FloatArray {
    public val size: Int
    public operator fun get(index: Int): Float
    public operator fun set(index: Int, value: Float)
    public operator fun iterator(): FloatIterator
    @GoIntrinsic("make(\$R, \$0)")
    public constructor(size: Int)
}

public class DoubleArray {
    public val size: Int
    public operator fun get(index: Int): Double
    public operator fun set(index: Int, value: Double)
    public operator fun iterator(): DoubleIterator
    @GoIntrinsic("make(\$R, \$0)")
    public constructor(size: Int)
}

public fun <T> arrayOf(vararg elements: T): Array<T>
public fun booleanArrayOf(vararg elements: Boolean): BooleanArray
public fun charArrayOf(vararg elements: Char): CharArray
public fun byteArrayOf(vararg elements: Byte): ByteArray
public fun shortArrayOf(vararg elements: Short): ShortArray
public fun intArrayOf(vararg elements: Int): IntArray
public fun longArrayOf(vararg elements: Long): LongArray
public fun floatArrayOf(vararg elements: Float): FloatArray
public fun doubleArrayOf(vararg elements: Double): DoubleArray
public fun <T> arrayOfNulls(size: Int): Array<T?>

/** Only meaningful as the source of a `for` loop (`for (i in a.indices)`). */
public val Array<*>.indices: kotlin.ranges.IntRange get() = 0..size - 1
public val BooleanArray.indices: kotlin.ranges.IntRange get() = 0..size - 1
public val CharArray.indices: kotlin.ranges.IntRange get() = 0..size - 1
public val ByteArray.indices: kotlin.ranges.IntRange get() = 0..size - 1
public val ShortArray.indices: kotlin.ranges.IntRange get() = 0..size - 1
public val IntArray.indices: kotlin.ranges.IntRange get() = 0..size - 1
public val LongArray.indices: kotlin.ranges.IntRange get() = 0..size - 1
public val FloatArray.indices: kotlin.ranges.IntRange get() = 0..size - 1
public val DoubleArray.indices: kotlin.ranges.IntRange get() = 0..size - 1

/** Only meaningful as the source of a `for` loop: `for ((i, x) in a.withIndex())`. */
public fun <T> Array<T>.withIndex(): Iterable<IndexedValue<T>>
public fun BooleanArray.withIndex(): Iterable<IndexedValue<Boolean>>
public fun CharArray.withIndex(): Iterable<IndexedValue<Char>>
public fun ByteArray.withIndex(): Iterable<IndexedValue<Byte>>
public fun ShortArray.withIndex(): Iterable<IndexedValue<Short>>
public fun IntArray.withIndex(): Iterable<IndexedValue<Int>>
public fun LongArray.withIndex(): Iterable<IndexedValue<Long>>
public fun FloatArray.withIndex(): Iterable<IndexedValue<Float>>
public fun DoubleArray.withIndex(): Iterable<IndexedValue<Double>>

// Bytes and strings (S5-07): a Go `[]byte` of a binding stub is a `List<Byte>`, which is the same Go slice as a `ByteArray` (a `[]int8`, D3).

/** The UTF-8 bytes of the string (a copy). */
@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.EncodeToByteArray(\$0)")
public fun String.encodeToByteArray(): ByteArray

/** The string that the UTF-8 bytes spell (a copy). */
@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.DecodeToString(\$0)")
public fun ByteArray.decodeToString(): String

/** The bytes as a read-only list: the same slice, not a copy (a change of the array shows in the list, as in Kotlin). */
@GoIntrinsic("\$0")
public fun ByteArray.asList(): List<Byte>

/** The bytes of the list as an array (a copy). */
@GoIntrinsic("slices.Clone(\$0)")
public fun List<Byte>.toByteArray(): ByteArray
