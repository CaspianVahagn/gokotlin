@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin

import gokotlin.internal.GoIntrinsic
import kotlin.collections.*

// Arrays are Go slices (S1-06): `Array<T>` is `[]T`, `IntArray` is `[]int`. S2-03 adds `iterator()` (only a `for` loop uses it, the
// loop lowering turns it into `for _, x := range a`), `indices` and the sized constructors `IntArray(n)`. P-10 adds the constructors with an
// initializer (`Array(n) { }`, `IntArray(n) { }`: inline functions of the same name), `arrayOfNulls`, `copyOf`, `copyOfRange`, `fill`,
// `contentEquals`, `contentToString` and `toList` (Q69); the rest of the array API is Q53.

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
@GoIntrinsic("make(\$R, \$0)")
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

// ------------------------------------------------------------ the array API (P-10, Q69)
// An array is a Go slice, so the copies are `slices.Clone` and the elements of a list made of an array are a copy (`toList`), as in Kotlin.
// Generated once from a table per element type; edit by hand from here on.

/** `Array(size) { index -> element }`: the array of the elements the lambda makes (the function of the same name as the class, as in Kotlin's `List(n) { }`). */
public inline fun <T> Array(size: Int, init: (Int) -> T): Array<T> {
    val result = newArray<T>(size)
    for (i in 0 until size) result[i] = init(i)
    return result
}

/** An array of [size] zero values (`make([]T, size)`): the helper of `Array(size) { }`; for `T` without a Go zero value use `arrayOfNulls`. */
@GoIntrinsic("make(\$R, \$0)")
public fun <T> newArray(size: Int): Array<T>

@GoIntrinsic("slices.Clone(\$0)")
public fun <T> Array<T>.copyOf(): Array<T>

/** The elements from [fromIndex] (inclusive) to [toIndex] (exclusive) as a new array; a [toIndex] beyond the size is a Go slice-bounds panic (Kotlin: an exception). */
@GoIntrinsic("slices.Clone(\$0[\$1:\$2:len(\$0)])")
public fun <T> Array<T>.copyOfRange(fromIndex: Int, toIndex: Int): Array<T>

public inline fun <T> Array<T>.fill(element: T, fromIndex: Int = 0, toIndex: Int = size) {
    for (i in fromIndex until toIndex) this[i] = element
}

/** Equal sizes and equal elements (`rt.Equals`, so a class with an `equals` is compared by it). */
@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.Equals(\$0, \$1)")
public infix fun <T> Array<T>.contentEquals(other: Array<T>): Boolean

/** `[a, b]`, the text of a list. */
@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.ToString(\$0)")
public fun <T> Array<T>.contentToString(): String

@GoIntrinsic("slices.Clone(\$0)")
public fun <T> Array<T>.toList(): List<T>

public inline fun BooleanArray(size: Int, init: (Int) -> Boolean): BooleanArray {
    val result = BooleanArray(size)
    for (i in 0 until size) result[i] = init(i)
    return result
}

@GoIntrinsic("slices.Clone(\$0)")
public fun BooleanArray.copyOf(): BooleanArray

/** A copy of [newSize] elements: shorter cuts, longer is padded with zeros. */
@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.Resize(\$0, \$1)")
public fun BooleanArray.copyOf(newSize: Int): BooleanArray

@GoIntrinsic("slices.Clone(\$0[\$1:\$2:len(\$0)])")
public fun BooleanArray.copyOfRange(fromIndex: Int, toIndex: Int): BooleanArray

public inline fun BooleanArray.fill(element: Boolean, fromIndex: Int = 0, toIndex: Int = size) {
    for (i in fromIndex until toIndex) this[i] = element
}

@GoIntrinsic("slices.Equal(\$0, \$1)")
public infix fun BooleanArray.contentEquals(other: BooleanArray): Boolean

@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.ToString(\$0)")
public fun BooleanArray.contentToString(): String

@GoIntrinsic("slices.Clone(\$0)")
public fun BooleanArray.toList(): List<Boolean>

public inline fun CharArray(size: Int, init: (Int) -> Char): CharArray {
    val result = CharArray(size)
    for (i in 0 until size) result[i] = init(i)
    return result
}

@GoIntrinsic("slices.Clone(\$0)")
public fun CharArray.copyOf(): CharArray

/** A copy of [newSize] elements: shorter cuts, longer is padded with zeros. */
@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.Resize(\$0, \$1)")
public fun CharArray.copyOf(newSize: Int): CharArray

@GoIntrinsic("slices.Clone(\$0[\$1:\$2:len(\$0)])")
public fun CharArray.copyOfRange(fromIndex: Int, toIndex: Int): CharArray

public inline fun CharArray.fill(element: Char, fromIndex: Int = 0, toIndex: Int = size) {
    for (i in fromIndex until toIndex) this[i] = element
}

@GoIntrinsic("slices.Equal(\$0, \$1)")
public infix fun CharArray.contentEquals(other: CharArray): Boolean

@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.ToString(\$0)")
public fun CharArray.contentToString(): String

@GoIntrinsic("slices.Clone(\$0)")
public fun CharArray.toList(): List<Char>

public inline fun ByteArray(size: Int, init: (Int) -> Byte): ByteArray {
    val result = ByteArray(size)
    for (i in 0 until size) result[i] = init(i)
    return result
}

@GoIntrinsic("slices.Clone(\$0)")
public fun ByteArray.copyOf(): ByteArray

/** A copy of [newSize] elements: shorter cuts, longer is padded with zeros. */
@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.Resize(\$0, \$1)")
public fun ByteArray.copyOf(newSize: Int): ByteArray

@GoIntrinsic("slices.Clone(\$0[\$1:\$2:len(\$0)])")
public fun ByteArray.copyOfRange(fromIndex: Int, toIndex: Int): ByteArray

public inline fun ByteArray.fill(element: Byte, fromIndex: Int = 0, toIndex: Int = size) {
    for (i in fromIndex until toIndex) this[i] = element
}

@GoIntrinsic("slices.Equal(\$0, \$1)")
public infix fun ByteArray.contentEquals(other: ByteArray): Boolean

@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.ToString(\$0)")
public fun ByteArray.contentToString(): String

@GoIntrinsic("slices.Clone(\$0)")
public fun ByteArray.toList(): List<Byte>

public inline fun ShortArray(size: Int, init: (Int) -> Short): ShortArray {
    val result = ShortArray(size)
    for (i in 0 until size) result[i] = init(i)
    return result
}

@GoIntrinsic("slices.Clone(\$0)")
public fun ShortArray.copyOf(): ShortArray

/** A copy of [newSize] elements: shorter cuts, longer is padded with zeros. */
@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.Resize(\$0, \$1)")
public fun ShortArray.copyOf(newSize: Int): ShortArray

@GoIntrinsic("slices.Clone(\$0[\$1:\$2:len(\$0)])")
public fun ShortArray.copyOfRange(fromIndex: Int, toIndex: Int): ShortArray

public inline fun ShortArray.fill(element: Short, fromIndex: Int = 0, toIndex: Int = size) {
    for (i in fromIndex until toIndex) this[i] = element
}

@GoIntrinsic("slices.Equal(\$0, \$1)")
public infix fun ShortArray.contentEquals(other: ShortArray): Boolean

@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.ToString(\$0)")
public fun ShortArray.contentToString(): String

@GoIntrinsic("slices.Clone(\$0)")
public fun ShortArray.toList(): List<Short>

public inline fun IntArray(size: Int, init: (Int) -> Int): IntArray {
    val result = IntArray(size)
    for (i in 0 until size) result[i] = init(i)
    return result
}

@GoIntrinsic("slices.Clone(\$0)")
public fun IntArray.copyOf(): IntArray

/** A copy of [newSize] elements: shorter cuts, longer is padded with zeros. */
@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.Resize(\$0, \$1)")
public fun IntArray.copyOf(newSize: Int): IntArray

@GoIntrinsic("slices.Clone(\$0[\$1:\$2:len(\$0)])")
public fun IntArray.copyOfRange(fromIndex: Int, toIndex: Int): IntArray

public inline fun IntArray.fill(element: Int, fromIndex: Int = 0, toIndex: Int = size) {
    for (i in fromIndex until toIndex) this[i] = element
}

@GoIntrinsic("slices.Equal(\$0, \$1)")
public infix fun IntArray.contentEquals(other: IntArray): Boolean

@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.ToString(\$0)")
public fun IntArray.contentToString(): String

@GoIntrinsic("slices.Clone(\$0)")
public fun IntArray.toList(): List<Int>

public inline fun LongArray(size: Int, init: (Int) -> Long): LongArray {
    val result = LongArray(size)
    for (i in 0 until size) result[i] = init(i)
    return result
}

@GoIntrinsic("slices.Clone(\$0)")
public fun LongArray.copyOf(): LongArray

/** A copy of [newSize] elements: shorter cuts, longer is padded with zeros. */
@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.Resize(\$0, \$1)")
public fun LongArray.copyOf(newSize: Int): LongArray

@GoIntrinsic("slices.Clone(\$0[\$1:\$2:len(\$0)])")
public fun LongArray.copyOfRange(fromIndex: Int, toIndex: Int): LongArray

public inline fun LongArray.fill(element: Long, fromIndex: Int = 0, toIndex: Int = size) {
    for (i in fromIndex until toIndex) this[i] = element
}

@GoIntrinsic("slices.Equal(\$0, \$1)")
public infix fun LongArray.contentEquals(other: LongArray): Boolean

@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.ToString(\$0)")
public fun LongArray.contentToString(): String

@GoIntrinsic("slices.Clone(\$0)")
public fun LongArray.toList(): List<Long>

public inline fun FloatArray(size: Int, init: (Int) -> Float): FloatArray {
    val result = FloatArray(size)
    for (i in 0 until size) result[i] = init(i)
    return result
}

@GoIntrinsic("slices.Clone(\$0)")
public fun FloatArray.copyOf(): FloatArray

/** A copy of [newSize] elements: shorter cuts, longer is padded with zeros. */
@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.Resize(\$0, \$1)")
public fun FloatArray.copyOf(newSize: Int): FloatArray

@GoIntrinsic("slices.Clone(\$0[\$1:\$2:len(\$0)])")
public fun FloatArray.copyOfRange(fromIndex: Int, toIndex: Int): FloatArray

public inline fun FloatArray.fill(element: Float, fromIndex: Int = 0, toIndex: Int = size) {
    for (i in fromIndex until toIndex) this[i] = element
}

@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.Equals(\$0, \$1)")
public infix fun FloatArray.contentEquals(other: FloatArray): Boolean

@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.ToString(\$0)")
public fun FloatArray.contentToString(): String

@GoIntrinsic("slices.Clone(\$0)")
public fun FloatArray.toList(): List<Float>

public inline fun DoubleArray(size: Int, init: (Int) -> Double): DoubleArray {
    val result = DoubleArray(size)
    for (i in 0 until size) result[i] = init(i)
    return result
}

@GoIntrinsic("slices.Clone(\$0)")
public fun DoubleArray.copyOf(): DoubleArray

/** A copy of [newSize] elements: shorter cuts, longer is padded with zeros. */
@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.Resize(\$0, \$1)")
public fun DoubleArray.copyOf(newSize: Int): DoubleArray

@GoIntrinsic("slices.Clone(\$0[\$1:\$2:len(\$0)])")
public fun DoubleArray.copyOfRange(fromIndex: Int, toIndex: Int): DoubleArray

public inline fun DoubleArray.fill(element: Double, fromIndex: Int = 0, toIndex: Int = size) {
    for (i in fromIndex until toIndex) this[i] = element
}

@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.Equals(\$0, \$1)")
public infix fun DoubleArray.contentEquals(other: DoubleArray): Boolean

@GoIntrinsic("`github.com/gokotlin/gokotlin/rt`.ToString(\$0)")
public fun DoubleArray.contentToString(): String

@GoIntrinsic("slices.Clone(\$0)")
public fun DoubleArray.toList(): List<Double>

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
