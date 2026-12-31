@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin

import gokotlin.internal.GoIntrinsic
import gokotlin.internal.checkFill
import gokotlin.internal.arrayCopyInto
import kotlin.collections.*

// Arrays are Go slices (S1-06): `Array<T>` is `[]T`, `IntArray` is `[]int`. S2-03 adds `iterator()` (only a `for` loop uses it, the
// loop lowering turns it into `for _, x := range a`), `indices` and the sized constructors `IntArray(n)`. P-10 adds the constructors with an
// initializer (`Array(n) { }`, `IntArray(n) { }`: inline functions of the same name), `arrayOfNulls`, `copyOf`, `copyOfRange`, `fill`,
// `contentEquals`, `contentToString` and `toList` (Q69); the rest of the array API is Q53.

/**
 * P-503: what `Array<T>`, `IntArray`, ... have in common, so that each function that reads an array is written once (kotlin/collections/ArrayFunctions.kt).
 * An array is not an `Iterable`; do not use this type in a program.
 */
public interface ArraySource<out E>

public class Array<T> private constructor() : ArraySource<T> {
    public val size: Int
    public operator fun get(index: Int): T
    public operator fun set(index: Int, value: T)
    public operator fun iterator(): Iterator<T>
}

public class BooleanArray : ArraySource<Boolean> {
    public val size: Int
    public operator fun get(index: Int): Boolean
    public operator fun set(index: Int, value: Boolean)
    public operator fun iterator(): Iterator<Boolean>
    @GoIntrinsic("make(\$R, \$0)")
    public constructor(size: Int)
}

public class CharArray : ArraySource<Char> {
    public val size: Int
    public operator fun get(index: Int): Char
    public operator fun set(index: Int, value: Char)
    public operator fun iterator(): Iterator<Char>
    @GoIntrinsic("make(\$R, \$0)")
    public constructor(size: Int)
}

public class ByteArray : ArraySource<Byte> {
    public val size: Int
    public operator fun get(index: Int): Byte
    public operator fun set(index: Int, value: Byte)
    public operator fun iterator(): Iterator<Byte>
    @GoIntrinsic("make(\$R, \$0)")
    public constructor(size: Int)
}

public class ShortArray : ArraySource<Short> {
    public val size: Int
    public operator fun get(index: Int): Short
    public operator fun set(index: Int, value: Short)
    public operator fun iterator(): Iterator<Short>
    @GoIntrinsic("make(\$R, \$0)")
    public constructor(size: Int)
}

public class IntArray : ArraySource<Int> {
    public val size: Int
    public operator fun get(index: Int): Int
    public operator fun set(index: Int, value: Int)
    public operator fun iterator(): Iterator<Int>
    @GoIntrinsic("make(\$R, \$0)")
    public constructor(size: Int)
}

public class LongArray : ArraySource<Long> {
    public val size: Int
    public operator fun get(index: Int): Long
    public operator fun set(index: Int, value: Long)
    public operator fun iterator(): Iterator<Long>
    @GoIntrinsic("make(\$R, \$0)")
    public constructor(size: Int)
}

public class FloatArray : ArraySource<Float> {
    public val size: Int
    public operator fun get(index: Int): Float
    public operator fun set(index: Int, value: Float)
    public operator fun iterator(): Iterator<Float>
    @GoIntrinsic("make(\$R, \$0)")
    public constructor(size: Int)
}

public class DoubleArray : ArraySource<Double> {
    public val size: Int
    public operator fun get(index: Int): Double
    public operator fun set(index: Int, value: Double)
    public operator fun iterator(): Iterator<Double>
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

/** P-83: `len(a) == 0` / `len(a) > 0`. */
public inline fun Array<*>.isEmpty(): Boolean = size == 0
public inline fun Array<*>.isNotEmpty(): Boolean = size > 0
public inline fun BooleanArray.isEmpty(): Boolean = size == 0
public inline fun BooleanArray.isNotEmpty(): Boolean = size > 0
public inline fun CharArray.isEmpty(): Boolean = size == 0
public inline fun CharArray.isNotEmpty(): Boolean = size > 0
public inline fun ByteArray.isEmpty(): Boolean = size == 0
public inline fun ByteArray.isNotEmpty(): Boolean = size > 0
public inline fun ShortArray.isEmpty(): Boolean = size == 0
public inline fun ShortArray.isNotEmpty(): Boolean = size > 0
public inline fun IntArray.isEmpty(): Boolean = size == 0
public inline fun IntArray.isNotEmpty(): Boolean = size > 0
public inline fun LongArray.isEmpty(): Boolean = size == 0
public inline fun LongArray.isNotEmpty(): Boolean = size > 0
public inline fun FloatArray.isEmpty(): Boolean = size == 0
public inline fun FloatArray.isNotEmpty(): Boolean = size > 0
public inline fun DoubleArray.isEmpty(): Boolean = size == 0
public inline fun DoubleArray.isNotEmpty(): Boolean = size > 0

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
// An array is a Go slice, so the copies are `append($R{}, xs...)` and the elements of a list made of an array are a copy (`toList`), as in Kotlin. Not `slices.Clone`:
// the copy of a nil Go slice (an empty array or list from Go) must be empty and non-nil, as every collection the program makes (ADR-0019, P-204).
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

@GoIntrinsic("append(\$R{}, \$0...)")
public fun <T> Array<T>.copyOf(): Array<T>

/** The elements from [fromIndex] (inclusive) to [toIndex] (exclusive) as a new array; a [toIndex] beyond the size is a Go slice-bounds panic (Kotlin: an exception). */
@GoIntrinsic("append(\$R{}, \$0[\$1:\$2]...)")
public fun <T> Array<T>.copyOfRange(fromIndex: Int, toIndex: Int): Array<T>

public inline fun <T> Array<T>.fill(element: T, fromIndex: Int = 0, toIndex: Int = size) {
    checkFill(fromIndex, toIndex, size)
    for (i in fromIndex until toIndex) this[i] = element
}

/** Equal sizes and equal elements (`rt.Equals`, so a class with an `equals` is compared by it). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Equals(\$0, \$1)")
public infix fun <T> Array<out T>.contentEquals(other: Array<out T>): Boolean

/** `[a, b]`, the text of a list. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToString(\$0)")
public fun <T> Array<T>.contentToString(): String

@GoIntrinsic("append(\$R{}, \$0...)")
public fun <T> Array<T>.toList(): List<T>

/** `x in array` (P-114, Q453): [element] equals one of the elements, by the equality of `==` like `List.contains` (P-176: `slices.Contains` for Int / String / an enum). */
@GoIntrinsic("slices.Contains(\$0, \$1)", equalsTarget = "`github.com/CaspianVahagn/gokotlin/rt`.ListContains(\$0, \$1)")
public operator fun <T> Array<out T>.contains(element: T): Boolean

/** The index of the first element equal to [element] (`==`), or -1 (P-176). */
@GoIntrinsic("slices.Index(\$0, \$1)", equalsTarget = "`github.com/CaspianVahagn/gokotlin/rt`.ListIndexOf(\$0, \$1)")
public fun <T> Array<out T>.indexOf(element: T): Int

/** The index of the last element equal to [element] (`==`), or -1 (P-176). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.LastIndex(\$0, \$1)", equalsTarget = "`github.com/CaspianVahagn/gokotlin/rt`.ListLastIndexOf(\$0, \$1)")
public fun <T> Array<out T>.lastIndexOf(element: T): Int

public inline fun BooleanArray(size: Int, init: (Int) -> Boolean): BooleanArray {
    val result = BooleanArray(size)
    for (i in 0 until size) result[i] = init(i)
    return result
}

@GoIntrinsic("append(\$R{}, \$0...)")
public fun BooleanArray.copyOf(): BooleanArray

/** A copy of [newSize] elements: shorter cuts, longer is padded with zeros. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Resize(\$0, \$1)")
public fun BooleanArray.copyOf(newSize: Int): BooleanArray

@GoIntrinsic("append(\$R{}, \$0[\$1:\$2]...)")
public fun BooleanArray.copyOfRange(fromIndex: Int, toIndex: Int): BooleanArray

public inline fun BooleanArray.fill(element: Boolean, fromIndex: Int = 0, toIndex: Int = size) {
    checkFill(fromIndex, toIndex, size)
    for (i in fromIndex until toIndex) this[i] = element
}

@GoIntrinsic("slices.Equal(\$0, \$1)")
public infix fun BooleanArray.contentEquals(other: BooleanArray): Boolean

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToString(\$0)")
public fun BooleanArray.contentToString(): String

@GoIntrinsic("append(\$R{}, \$0...)")
public fun BooleanArray.toList(): List<Boolean>

public inline fun CharArray(size: Int, init: (Int) -> Char): CharArray {
    val result = CharArray(size)
    for (i in 0 until size) result[i] = init(i)
    return result
}

@GoIntrinsic("append(\$R{}, \$0...)")
public fun CharArray.copyOf(): CharArray

/** A copy of [newSize] elements: shorter cuts, longer is padded with zeros. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Resize(\$0, \$1)")
public fun CharArray.copyOf(newSize: Int): CharArray

@GoIntrinsic("append(\$R{}, \$0[\$1:\$2]...)")
public fun CharArray.copyOfRange(fromIndex: Int, toIndex: Int): CharArray

public inline fun CharArray.fill(element: Char, fromIndex: Int = 0, toIndex: Int = size) {
    checkFill(fromIndex, toIndex, size)
    for (i in fromIndex until toIndex) this[i] = element
}

@GoIntrinsic("slices.Equal(\$0, \$1)")
public infix fun CharArray.contentEquals(other: CharArray): Boolean

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToString(\$0)")
public fun CharArray.contentToString(): String

@GoIntrinsic("append(\$R{}, \$0...)")
public fun CharArray.toList(): List<Char>

public inline fun ByteArray(size: Int, init: (Int) -> Byte): ByteArray {
    val result = ByteArray(size)
    for (i in 0 until size) result[i] = init(i)
    return result
}

@GoIntrinsic("append(\$R{}, \$0...)")
public fun ByteArray.copyOf(): ByteArray

/** A copy of [newSize] elements: shorter cuts, longer is padded with zeros. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Resize(\$0, \$1)")
public fun ByteArray.copyOf(newSize: Int): ByteArray

@GoIntrinsic("append(\$R{}, \$0[\$1:\$2]...)")
public fun ByteArray.copyOfRange(fromIndex: Int, toIndex: Int): ByteArray

/** `a + b`: a new array with the elements of both (P-231, GK-076): one allocation of the joint size, never the memory of `a` or `b`, also when one is empty. */
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+len(\$1)), \$0...), \$1...)")
public operator fun ByteArray.plus(elements: ByteArray): ByteArray

/** `a + b`: a new array with the elements of `a` and then [element] (P-231). */
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+1), \$0...), \$1)")
public operator fun ByteArray.plus(element: Byte): ByteArray

public inline fun ByteArray.fill(element: Byte, fromIndex: Int = 0, toIndex: Int = size) {
    checkFill(fromIndex, toIndex, size)
    for (i in fromIndex until toIndex) this[i] = element
}

/** `bytes.Equal` over the same memory (P-382): the assembly `memequal`, not the element loop of `slices.Equal`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.EqualBytes(\$0, \$1)")
public infix fun ByteArray.contentEquals(other: ByteArray): Boolean

/** The index of the first element equal to [element], or -1 (P-382): `bytes.IndexByte` over the same memory (SIMD), no copy. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.IndexByte(\$0, \$1)")
public fun ByteArray.indexOf(element: Byte): Int

/** The index of the last element equal to [element], or -1 (P-382): `bytes.LastIndexByte` over the same memory. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.LastIndexByte(\$0, \$1)")
public fun ByteArray.lastIndexOf(element: Byte): Int

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToString(\$0)")
public fun ByteArray.contentToString(): String

@GoIntrinsic("append(\$R{}, \$0...)")
public fun ByteArray.toList(): List<Byte>

public inline fun ShortArray(size: Int, init: (Int) -> Short): ShortArray {
    val result = ShortArray(size)
    for (i in 0 until size) result[i] = init(i)
    return result
}

@GoIntrinsic("append(\$R{}, \$0...)")
public fun ShortArray.copyOf(): ShortArray

/** A copy of [newSize] elements: shorter cuts, longer is padded with zeros. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Resize(\$0, \$1)")
public fun ShortArray.copyOf(newSize: Int): ShortArray

@GoIntrinsic("append(\$R{}, \$0[\$1:\$2]...)")
public fun ShortArray.copyOfRange(fromIndex: Int, toIndex: Int): ShortArray

public inline fun ShortArray.fill(element: Short, fromIndex: Int = 0, toIndex: Int = size) {
    checkFill(fromIndex, toIndex, size)
    for (i in fromIndex until toIndex) this[i] = element
}

@GoIntrinsic("slices.Equal(\$0, \$1)")
public infix fun ShortArray.contentEquals(other: ShortArray): Boolean

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToString(\$0)")
public fun ShortArray.contentToString(): String

@GoIntrinsic("append(\$R{}, \$0...)")
public fun ShortArray.toList(): List<Short>

public inline fun IntArray(size: Int, init: (Int) -> Int): IntArray {
    val result = IntArray(size)
    for (i in 0 until size) result[i] = init(i)
    return result
}

@GoIntrinsic("append(\$R{}, \$0...)")
public fun IntArray.copyOf(): IntArray

/** A copy of [newSize] elements: shorter cuts, longer is padded with zeros. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Resize(\$0, \$1)")
public fun IntArray.copyOf(newSize: Int): IntArray

@GoIntrinsic("append(\$R{}, \$0[\$1:\$2]...)")
public fun IntArray.copyOfRange(fromIndex: Int, toIndex: Int): IntArray

public inline fun IntArray.fill(element: Int, fromIndex: Int = 0, toIndex: Int = size) {
    checkFill(fromIndex, toIndex, size)
    for (i in fromIndex until toIndex) this[i] = element
}

@GoIntrinsic("slices.Equal(\$0, \$1)")
public infix fun IntArray.contentEquals(other: IntArray): Boolean

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToString(\$0)")
public fun IntArray.contentToString(): String

@GoIntrinsic("append(\$R{}, \$0...)")
public fun IntArray.toList(): List<Int>

public inline fun LongArray(size: Int, init: (Int) -> Long): LongArray {
    val result = LongArray(size)
    for (i in 0 until size) result[i] = init(i)
    return result
}

@GoIntrinsic("append(\$R{}, \$0...)")
public fun LongArray.copyOf(): LongArray

/** A copy of [newSize] elements: shorter cuts, longer is padded with zeros. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Resize(\$0, \$1)")
public fun LongArray.copyOf(newSize: Int): LongArray

@GoIntrinsic("append(\$R{}, \$0[\$1:\$2]...)")
public fun LongArray.copyOfRange(fromIndex: Int, toIndex: Int): LongArray

public inline fun LongArray.fill(element: Long, fromIndex: Int = 0, toIndex: Int = size) {
    checkFill(fromIndex, toIndex, size)
    for (i in fromIndex until toIndex) this[i] = element
}

@GoIntrinsic("slices.Equal(\$0, \$1)")
public infix fun LongArray.contentEquals(other: LongArray): Boolean

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToString(\$0)")
public fun LongArray.contentToString(): String

@GoIntrinsic("append(\$R{}, \$0...)")
public fun LongArray.toList(): List<Long>

public inline fun FloatArray(size: Int, init: (Int) -> Float): FloatArray {
    val result = FloatArray(size)
    for (i in 0 until size) result[i] = init(i)
    return result
}

@GoIntrinsic("append(\$R{}, \$0...)")
public fun FloatArray.copyOf(): FloatArray

/** A copy of [newSize] elements: shorter cuts, longer is padded with zeros. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Resize(\$0, \$1)")
public fun FloatArray.copyOf(newSize: Int): FloatArray

@GoIntrinsic("append(\$R{}, \$0[\$1:\$2]...)")
public fun FloatArray.copyOfRange(fromIndex: Int, toIndex: Int): FloatArray

public inline fun FloatArray.fill(element: Float, fromIndex: Int = 0, toIndex: Int = size) {
    checkFill(fromIndex, toIndex, size)
    for (i in fromIndex until toIndex) this[i] = element
}

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Equals(\$0, \$1)")
public infix fun FloatArray.contentEquals(other: FloatArray): Boolean

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToString(\$0)")
public fun FloatArray.contentToString(): String

@GoIntrinsic("append(\$R{}, \$0...)")
public fun FloatArray.toList(): List<Float>

public inline fun DoubleArray(size: Int, init: (Int) -> Double): DoubleArray {
    val result = DoubleArray(size)
    for (i in 0 until size) result[i] = init(i)
    return result
}

@GoIntrinsic("append(\$R{}, \$0...)")
public fun DoubleArray.copyOf(): DoubleArray

/** A copy of [newSize] elements: shorter cuts, longer is padded with zeros. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Resize(\$0, \$1)")
public fun DoubleArray.copyOf(newSize: Int): DoubleArray

@GoIntrinsic("append(\$R{}, \$0[\$1:\$2]...)")
public fun DoubleArray.copyOfRange(fromIndex: Int, toIndex: Int): DoubleArray

public inline fun DoubleArray.fill(element: Double, fromIndex: Int = 0, toIndex: Int = size) {
    checkFill(fromIndex, toIndex, size)
    for (i in fromIndex until toIndex) this[i] = element
}

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Equals(\$0, \$1)")
public infix fun DoubleArray.contentEquals(other: DoubleArray): Boolean

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToString(\$0)")
public fun DoubleArray.contentToString(): String

@GoIntrinsic("append(\$R{}, \$0...)")
public fun DoubleArray.toList(): List<Double>

// ------------------------------------------------------------ slices (P-146, Q53)
// `first`, `last`, `firstOrNull`, `lastOrNull`, `drop`, `take`, `dropLast` and `takeLast` run the `List` code over `asList()`
// (the same memory), so `drop` / `take` return a copy as the `List` forms do; a negative count drops or takes nothing, as the `List` forms.

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SliceRange(\$0, \$1)")
public fun <T> Array<T>.slice(indices: kotlin.ranges.IntRange): List<T>
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SliceRange(\$0, \$1)")
public fun BooleanArray.slice(indices: kotlin.ranges.IntRange): List<Boolean>
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SliceRange(\$0, \$1)")
public fun CharArray.slice(indices: kotlin.ranges.IntRange): List<Char>
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SliceRange(\$0, \$1)")
public fun ByteArray.slice(indices: kotlin.ranges.IntRange): List<Byte>
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SliceRange(\$0, \$1)")
public fun ShortArray.slice(indices: kotlin.ranges.IntRange): List<Short>
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SliceRange(\$0, \$1)")
public fun IntArray.slice(indices: kotlin.ranges.IntRange): List<Int>
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SliceRange(\$0, \$1)")
public fun LongArray.slice(indices: kotlin.ranges.IntRange): List<Long>
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SliceRange(\$0, \$1)")
public fun FloatArray.slice(indices: kotlin.ranges.IntRange): List<Float>
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SliceRange(\$0, \$1)")
public fun DoubleArray.slice(indices: kotlin.ranges.IntRange): List<Double>

// Bytes and strings (S5-07, P-166): a Go `[]byte` of a binding stub is a `ByteArray` (a `[]int8`, D3); a `List<Byte>` is the same Go slice.

/** The UTF-8 bytes of the string (a copy). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.EncodeToByteArray(\$0)")
public fun String.encodeToByteArray(): ByteArray

/** The UTF-8 bytes of the string (a copy); the same as [encodeToByteArray] (UTF-8 is the only charset). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.EncodeToByteArray(\$0)")
public fun String.toByteArray(): ByteArray

/** The string that the UTF-8 bytes spell (a copy); each malformed sequence is one U+FFFD as on the JVM (`rt.ValidUTF8`, P-403). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.DecodeToString(\$0)")
public fun ByteArray.decodeToString(): String

/**
 * The string that the bytes `[startIndex, endIndex)` spell (P-312): Go's `string(b[startIndex:endIndex])`, one conversion and no copy of the range before it,
 * so `m[bytes.decodeToString(a, b)]` is a map read without an allocation (Go reads `m[string(b)]` in place). A range outside the array is a Go slice-bounds
 * panic (Kotlin throws `IndexOutOfBoundsException`); malformed UTF-8 becomes U+FFFD, as in [decodeToString]. Kotlin's `throwOnInvalidSequence` is not there.
 */
@GoIntrinsic("string(`github.com/CaspianVahagn/gokotlin/rt`.ValidUTF8(`github.com/CaspianVahagn/gokotlin/rt`.Bytes(\$0[\$1:\$2])))")
public fun ByteArray.decodeToString(startIndex: Int, endIndex: Int): String

/** As `decodeToString(startIndex, size)` (P-312). */
@GoIntrinsic("string(`github.com/CaspianVahagn/gokotlin/rt`.ValidUTF8(`github.com/CaspianVahagn/gokotlin/rt`.Bytes(\$0[\$1:])))")
public fun ByteArray.decodeToString(startIndex: Int): String

/**
 * The bytes as they are (P-421): Go's `string(b)`, no scan, so malformed UTF-8 is kept byte for byte, where [decodeToString] gives U+FFFD (P-403).
 * For code ported from Go that relies on `string(b)` keeping the bytes (`url.QueryEscape(string(b))`); the text is not checked, so Kotlin string
 * functions may see bytes that are not characters. One conversion, no copy beyond it.
 */
@GoIntrinsic("string(`github.com/CaspianVahagn/gokotlin/rt`.Bytes(\$0))")
public fun ByteArray.toGoString(): String

/** As [toGoString], of the bytes `[startIndex, endIndex)`; the range rules of [decodeToString] (P-312): a range outside the array is a Go slice-bounds panic. */
@GoIntrinsic("string(`github.com/CaspianVahagn/gokotlin/rt`.Bytes(\$0[\$1:\$2]))")
public fun ByteArray.toGoString(startIndex: Int, endIndex: Int): String

/** As `toGoString(startIndex, size)`: the rest of the array from [startIndex], the bytes as they are. */
@GoIntrinsic("string(`github.com/CaspianVahagn/gokotlin/rt`.Bytes(\$0[\$1:]))")
public fun ByteArray.toGoString(startIndex: Int): String

/**
 * The bytes `[fromIndex, toIndex)` of the array as a `ByteArray` over **the same memory** (P-312, ADR-0053): Go's `b[fromIndex:toIndex:toIndex]`, no copy. A write
 * through the view changes the array and the other way round, like [asList]; Go code that is given the view reads and fills those bytes in place
 * (`r.read(buf.view(n))`, `bytes.equal(key, buf.view(a, b))`, `binary.uvarint(buf.view(i))`). The capacity ends at [toIndex], so a Go `append`
 * to the view never writes into the array behind it. A range outside the array is a Go slice-bounds panic. Not Kotlin: use [copyOfRange] for a copy.
 */
@GoIntrinsic("\$0[\$1:\$2:\$2]")
public fun ByteArray.view(fromIndex: Int, toIndex: Int): ByteArray

/** As `view(fromIndex, size)` (P-312): the rest of the array from [fromIndex], same memory. */
@GoIntrinsic("\$0[\$1:len(\$0):len(\$0)]")
public fun ByteArray.view(fromIndex: Int): ByteArray

/**
 * The bytes as a string **without a copy** (P-333, MK-01, ADR-0053): Go's `unsafe.String`. The string shares the array's memory, so a write to the array after the call
 * changes a string (Go's rule: an immutable string must not change; map keys, `==`, hashes then break). Use it only for bytes that are not written again;
 * [decodeToString] is the copy, and a lookup `m[b.decodeToString(a, c)]` needs none. Not Kotlin.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.UnsafeString(\$0)")
public fun ByteArray.unsafeString(): String

/** As `view(from, to).unsafeString()` (P-333): the range as a string without a copy; the same hazard as [unsafeString]. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.UnsafeString(\$0[\$1:\$2:\$2])")
public fun ByteArray.unsafeString(fromIndex: Int, toIndex: Int): String

/** The string that the bytes of the list spell: one conversion (`rt.DecodeToString`), no copy of the slice before it. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.DecodeToString(\$0)")
public fun List<Byte>.decodeToString(): String

/** The bytes of the list as an array (a copy). */
@GoIntrinsic("append(\$R{}, \$0...)")
public fun Collection<Byte>.toByteArray(): ByteArray

/** The list, which nothing else holds, as an array: both are the same Go slice (P-497). */
@GoIntrinsic("\$0")
@PublishedApi
internal fun <T, A> List<T>.asOwnArray(): A

/** The elements of the set, in the order of a walk (P-497). */
public inline fun Set<Byte>.toByteArray(): ByteArray = toList().asOwnArray()

// ------------------------------------------------------------ the rest of the array API (P-22, Q199)
// `copyOf(newSize)` of an `Array<T>` is an `Array<T?>`; `sort` / `sorted` use `slices.Sort` for a Go ordered element and `rt.Compare` otherwise (Double / Float: NaN last, as Kotlin);
// `sum` is a loop; `toTypedArray` and `toList` copy; `asList` is the same memory (a change of the array shows in the list, as in Kotlin); `copyInto` is `rt.CopyInto`.

/** A copy of [newSize] elements: shorter cuts, longer is padded with `null`. */
public inline fun <T> Array<T>.copyOf(newSize: Int): Array<T?> {
    val result = arrayOfNulls<T>(newSize)
    val count = if (newSize < size) newSize else size
    for (i in 0 until count) result[i] = this[i]
    return result
}

/** Sorts the array in place (stable; the order of `compareTo`). */
@GoIntrinsic("slices.Sort(\$0)", statement = true, unorderedTarget = "`github.com/CaspianVahagn/gokotlin/rt`.SortInPlace(\$0)")
public fun <T : Comparable<T>> Array<T>.sort()

/** A sorted copy as a list; the array is not changed. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedOrdered(\$0)", unorderedTarget = "`github.com/CaspianVahagn/gokotlin/rt`.Sorted(\$0)")
public fun <T : Comparable<T>> Array<T>.sorted(): List<T>

public inline fun <T> Array<T>.copyInto(destination: Array<T>, destinationOffset: Int = 0, startIndex: Int = 0, endIndex: Int = size): Array<T> =
    arrayCopyInto(this, destination, destinationOffset, startIndex, endIndex)

/** The elements of the list as a new array. */
@GoIntrinsic("append(\$R{}, \$0...)")
public fun <T> Collection<T>.toTypedArray(): Array<T>

/** The elements of the set, in the order of a walk (P-497). */
public inline fun <T> Set<T>.toTypedArray(): Array<T> = toList().asOwnArray()

public inline fun BooleanArray.copyInto(destination: BooleanArray, destinationOffset: Int = 0, startIndex: Int = 0, endIndex: Int = size): BooleanArray =
    arrayCopyInto(this, destination, destinationOffset, startIndex, endIndex)

/** The elements of the list as a new array (a copy). */
@GoIntrinsic("append(\$R{}, \$0...)")
public fun Collection<Boolean>.toBooleanArray(): BooleanArray

/** The elements of the set, in the order of a walk (P-497). */
public inline fun Set<Boolean>.toBooleanArray(): BooleanArray = toList().asOwnArray()

public inline fun CharArray.copyInto(destination: CharArray, destinationOffset: Int = 0, startIndex: Int = 0, endIndex: Int = size): CharArray =
    arrayCopyInto(this, destination, destinationOffset, startIndex, endIndex)

/** The elements of the list as a new array (a copy). */
@GoIntrinsic("append(\$R{}, \$0...)")
public fun Collection<Char>.toCharArray(): CharArray

/** The elements of the set, in the order of a walk (P-497). */
public inline fun Set<Char>.toCharArray(): CharArray = toList().asOwnArray()

/** Sorts the array in place. */
@GoIntrinsic("slices.Sort(\$0)", statement = true)
public fun CharArray.sort()

/** A sorted copy as a list; the array is not changed. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedOrdered(\$0)")
public fun CharArray.sorted(): List<Char>

public inline fun ByteArray.copyInto(destination: ByteArray, destinationOffset: Int = 0, startIndex: Int = 0, endIndex: Int = size): ByteArray =
    arrayCopyInto(this, destination, destinationOffset, startIndex, endIndex)

/** Sorts the array in place. */
@GoIntrinsic("slices.Sort(\$0)", statement = true)
public fun ByteArray.sort()

/** A sorted copy as a list; the array is not changed. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedOrdered(\$0)")
public fun ByteArray.sorted(): List<Byte>

public inline fun ShortArray.copyInto(destination: ShortArray, destinationOffset: Int = 0, startIndex: Int = 0, endIndex: Int = size): ShortArray =
    arrayCopyInto(this, destination, destinationOffset, startIndex, endIndex)

/** The elements of the list as a new array (a copy). */
@GoIntrinsic("append(\$R{}, \$0...)")
public fun Collection<Short>.toShortArray(): ShortArray

/** The elements of the set, in the order of a walk (P-497). */
public inline fun Set<Short>.toShortArray(): ShortArray = toList().asOwnArray()

/** Sorts the array in place. */
@GoIntrinsic("slices.Sort(\$0)", statement = true)
public fun ShortArray.sort()

/** A sorted copy as a list; the array is not changed. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedOrdered(\$0)")
public fun ShortArray.sorted(): List<Short>

public inline fun IntArray.copyInto(destination: IntArray, destinationOffset: Int = 0, startIndex: Int = 0, endIndex: Int = size): IntArray =
    arrayCopyInto(this, destination, destinationOffset, startIndex, endIndex)

/** The elements of the list as a new array (a copy). */
@GoIntrinsic("append(\$R{}, \$0...)")
public fun Collection<Int>.toIntArray(): IntArray

/** The elements of the set, in the order of a walk (P-497). */
public inline fun Set<Int>.toIntArray(): IntArray = toList().asOwnArray()

/** Sorts the array in place. */
@GoIntrinsic("slices.Sort(\$0)", statement = true)
public fun IntArray.sort()

/** A sorted copy as a list; the array is not changed. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedOrdered(\$0)")
public fun IntArray.sorted(): List<Int>

public inline fun LongArray.copyInto(destination: LongArray, destinationOffset: Int = 0, startIndex: Int = 0, endIndex: Int = size): LongArray =
    arrayCopyInto(this, destination, destinationOffset, startIndex, endIndex)

/** The elements of the list as a new array (a copy). */
@GoIntrinsic("append(\$R{}, \$0...)")
public fun Collection<Long>.toLongArray(): LongArray

/** The elements of the set, in the order of a walk (P-497). */
public inline fun Set<Long>.toLongArray(): LongArray = toList().asOwnArray()

/** Sorts the array in place. */
@GoIntrinsic("slices.Sort(\$0)", statement = true)
public fun LongArray.sort()

/** A sorted copy as a list; the array is not changed. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedOrdered(\$0)")
public fun LongArray.sorted(): List<Long>

public inline fun FloatArray.copyInto(destination: FloatArray, destinationOffset: Int = 0, startIndex: Int = 0, endIndex: Int = size): FloatArray =
    arrayCopyInto(this, destination, destinationOffset, startIndex, endIndex)

/** The elements of the list as a new array (a copy). */
@GoIntrinsic("append(\$R{}, \$0...)")
public fun Collection<Float>.toFloatArray(): FloatArray

/** The elements of the set, in the order of a walk (P-497). */
public inline fun Set<Float>.toFloatArray(): FloatArray = toList().asOwnArray()

/** Sorts the array in place. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortInPlace(\$0)", statement = true)
public fun FloatArray.sort()

/** A sorted copy as a list; the array is not changed. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Sorted(\$0)")
public fun FloatArray.sorted(): List<Float>

public inline fun DoubleArray.copyInto(destination: DoubleArray, destinationOffset: Int = 0, startIndex: Int = 0, endIndex: Int = size): DoubleArray =
    arrayCopyInto(this, destination, destinationOffset, startIndex, endIndex)

/** The elements of the list as a new array (a copy). */
@GoIntrinsic("append(\$R{}, \$0...)")
public fun Collection<Double>.toDoubleArray(): DoubleArray

/** The elements of the set, in the order of a walk (P-497). */
public inline fun Set<Double>.toDoubleArray(): DoubleArray = toList().asOwnArray()

/** Sorts the array in place. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortInPlace(\$0)", statement = true)
public fun DoubleArray.sort()

/** A sorted copy as a list; the array is not changed. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Sorted(\$0)")
public fun DoubleArray.sorted(): List<Double>

// ------------------------------------------------------------ reverse, sortDescending, min, max (P-24, Q207)
// `reverse` is `slices.Reverse`; `sortDescending` sorts, then reverses (a Go ordered element) or is `rt.SortDescendingFunc` (Double / Float / a class: Compare, NaN first);
// `min` / `max` fail on an empty array (Kotlin: NoSuchElementException); `min` / `max` of Doubles and Floats are NaN when an element is NaN, as in Kotlin, and -0.0 is less than 0.0 (`rt.MinFloats`, P-664).
/** Reverses the array in place. */
@GoIntrinsic("slices.Reverse(\$0)", statement = true)
public fun <T> Array<T>.reverse()

/** Reverses the array in place. */
@GoIntrinsic("slices.Reverse(\$0)", statement = true)
public fun BooleanArray.reverse()

/** Reverses the array in place. */
@GoIntrinsic("slices.Reverse(\$0)", statement = true)
public fun CharArray.reverse()

/** Reverses the array in place. */
@GoIntrinsic("slices.Reverse(\$0)", statement = true)
public fun ByteArray.reverse()

/** A copy of the array in reverse order (P-166: the `(ByteArray) -> ByteArray` of a Go `func([]byte) []byte`, `re.replaceAllFunc(src) { it.reversedArray() }`). */
public inline fun ByteArray.reversedArray(): ByteArray {
    val result = copyOf()
    result.reverse()
    return result
}

/** Reverses the array in place. */
@GoIntrinsic("slices.Reverse(\$0)", statement = true)
public fun ShortArray.reverse()

/** Reverses the array in place. */
@GoIntrinsic("slices.Reverse(\$0)", statement = true)
public fun IntArray.reverse()

/** Reverses the array in place. */
@GoIntrinsic("slices.Reverse(\$0)", statement = true)
public fun LongArray.reverse()

/** Reverses the array in place. */
@GoIntrinsic("slices.Reverse(\$0)", statement = true)
public fun FloatArray.reverse()

/** Reverses the array in place. */
@GoIntrinsic("slices.Reverse(\$0)", statement = true)
public fun DoubleArray.reverse()

/** Sorts the array in place, the greatest first. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortDescendingOrdered(\$0)", statement = true, unorderedTarget = "`github.com/CaspianVahagn/gokotlin/rt`.SortDescendingFunc(\$0)")
public fun <T : Comparable<T>> Array<T>.sortDescending()

/** Sorts the array in place, the greatest first. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortDescendingOrdered(\$0)", statement = true)
public fun CharArray.sortDescending()

/** Sorts the array in place, the greatest first. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortDescendingOrdered(\$0)", statement = true)
public fun ByteArray.sortDescending()

/** Sorts the array in place, the greatest first. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortDescendingOrdered(\$0)", statement = true)
public fun ShortArray.sortDescending()

/** Sorts the array in place, the greatest first. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortDescendingOrdered(\$0)", statement = true)
public fun IntArray.sortDescending()

/** Sorts the array in place, the greatest first. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortDescendingOrdered(\$0)", statement = true)
public fun LongArray.sortDescending()

/** Sorts the array in place, the greatest first. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortDescendingFunc(\$0)", statement = true)
public fun FloatArray.sortDescending()

/** Sorts the array in place, the greatest first. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortDescendingFunc(\$0)", statement = true)
public fun DoubleArray.sortDescending()

/** The smallest element; fails on an empty array (Kotlin: NoSuchElementException). */
public inline fun <T : Comparable<T>> Array<T>.min(): T {
    if (size == 0) {
        panicEmptyCollection("Array is empty.")
    }
    var best = this[0]
    for (i in 1 until size) {
        val v = this[i]
        if (v < best) {
            best = v
        }
    }
    return best
}

/** The greatest element; fails on an empty array (Kotlin: NoSuchElementException). */
public inline fun <T : Comparable<T>> Array<T>.max(): T {
    if (size == 0) {
        panicEmptyCollection("Array is empty.")
    }
    var best = this[0]
    for (i in 1 until size) {
        val v = this[i]
        if (v > best) {
            best = v
        }
    }
    return best
}

/** The smallest element; fails on an empty array (Kotlin: NoSuchElementException). */
public inline fun IntArray.min(): Int {
    if (size == 0) {
        panicEmptyCollection("Array is empty.")
    }
    var best = this[0]
    for (i in 1 until size) {
        val v = this[i]
        if (v < best) {
            best = v
        }
    }
    return best
}

/** The greatest element; fails on an empty array (Kotlin: NoSuchElementException). */
public inline fun IntArray.max(): Int {
    if (size == 0) {
        panicEmptyCollection("Array is empty.")
    }
    var best = this[0]
    for (i in 1 until size) {
        val v = this[i]
        if (v > best) {
            best = v
        }
    }
    return best
}

/** The smallest element; fails on an empty array (Kotlin: NoSuchElementException). */
public inline fun LongArray.min(): Long {
    if (size == 0) {
        panicEmptyCollection("Array is empty.")
    }
    var best = this[0]
    for (i in 1 until size) {
        val v = this[i]
        if (v < best) {
            best = v
        }
    }
    return best
}

/** The greatest element; fails on an empty array (Kotlin: NoSuchElementException). */
public inline fun LongArray.max(): Long {
    if (size == 0) {
        panicEmptyCollection("Array is empty.")
    }
    var best = this[0]
    for (i in 1 until size) {
        val v = this[i]
        if (v > best) {
            best = v
        }
    }
    return best
}

/** The smallest element; fails on an empty array (Kotlin: NoSuchElementException). */
public inline fun DoubleArray.min(): Double {
    if (size == 0) {
        panicEmptyCollection("Array is empty.")
    }
    return minFloats(this)
}

/** As [DoubleArray.min]. */
public inline fun Array<Double>.min(): Double {
    if (size == 0) {
        panicEmptyCollection("Array is empty.")
    }
    return minFloats(this)
}

/** The greatest element; fails on an empty array (Kotlin: NoSuchElementException). */
public inline fun DoubleArray.max(): Double {
    if (size == 0) {
        panicEmptyCollection("Array is empty.")
    }
    return maxFloats(this)
}

/** As [DoubleArray.max]. */
public inline fun Array<Double>.max(): Double {
    if (size == 0) {
        panicEmptyCollection("Array is empty.")
    }
    return maxFloats(this)
}

/** The smallest element; fails on an empty array (Kotlin: NoSuchElementException). */
public inline fun FloatArray.min(): Float {
    if (size == 0) {
        panicEmptyCollection("Array is empty.")
    }
    return minFloats(this)
}

/** As [FloatArray.min]. */
public inline fun Array<Float>.min(): Float {
    if (size == 0) {
        panicEmptyCollection("Array is empty.")
    }
    return minFloats(this)
}

/** The greatest element; fails on an empty array (Kotlin: NoSuchElementException). */
public inline fun FloatArray.max(): Float {
    if (size == 0) {
        panicEmptyCollection("Array is empty.")
    }
    return maxFloats(this)
}

/** As [FloatArray.max]. */
public inline fun Array<Float>.max(): Float {
    if (size == 0) {
        panicEmptyCollection("Array is empty.")
    }
    return maxFloats(this)
}

/** The least element of an array that is not empty: NaN if an element is NaN, -0.0 is less than 0.0 (P-664). Stdlib-internal. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.MinFloats(\$0)")
@PublishedApi
internal fun minFloats(array: DoubleArray): Double

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.MinFloats(\$0)")
@PublishedApi
internal fun minFloats(array: Array<Double>): Double

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.MinFloats(\$0)")
@PublishedApi
internal fun minFloats(array: FloatArray): Float

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.MinFloats(\$0)")
@PublishedApi
internal fun minFloats(array: Array<Float>): Float

/** The greatest element of an array that is not empty: NaN if an element is NaN, -0.0 is less than 0.0 (P-664). Stdlib-internal. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.MaxFloats(\$0)")
@PublishedApi
internal fun maxFloats(array: DoubleArray): Double

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.MaxFloats(\$0)")
@PublishedApi
internal fun maxFloats(array: Array<Double>): Double

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.MaxFloats(\$0)")
@PublishedApi
internal fun maxFloats(array: FloatArray): Float

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.MaxFloats(\$0)")
@PublishedApi
internal fun maxFloats(array: Array<Float>): Float

// ------------------------------------------------------------ primitive array operations (P-335, MK-25, MK-15)
// `all`, `any`, `none`, `count`, `forEach`, `forEachIndexed`, `indexOfFirst`, `contains` and `lastIndex` of the primitive arrays run the `List` code over `asList()`
// (the same memory): the inlined body is a `for _, x := range a` loop, no copy, no closure. `x in a` is `contains`.

@get:GoIntrinsic("len(\$0) - 1")
public val Array<*>.lastIndex: Int get() = size - 1

@get:GoIntrinsic("len(\$0) - 1")
public val BooleanArray.lastIndex: Int get() = size - 1
public inline fun BooleanArray.any(): Boolean = size > 0
public inline fun BooleanArray.none(): Boolean = size == 0
public inline fun BooleanArray.count(): Int = size
public inline operator fun BooleanArray.contains(element: Boolean): Boolean = asList().contains(element)

@get:GoIntrinsic("len(\$0) - 1")
public val CharArray.lastIndex: Int get() = size - 1
public inline fun CharArray.any(): Boolean = size > 0
public inline fun CharArray.none(): Boolean = size == 0
public inline fun CharArray.count(): Int = size
public inline operator fun CharArray.contains(element: Char): Boolean = asList().contains(element)

@get:GoIntrinsic("len(\$0) - 1")
public val ByteArray.lastIndex: Int get() = size - 1
public inline fun ByteArray.any(): Boolean = size > 0
public inline fun ByteArray.none(): Boolean = size == 0
public inline fun ByteArray.count(): Int = size
/** `x in bytes` (P-382): `bytes.IndexByte` over the same memory (SIMD). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.IndexByte(\$0, \$1) >= 0")
public operator fun ByteArray.contains(element: Byte): Boolean

@get:GoIntrinsic("len(\$0) - 1")
public val ShortArray.lastIndex: Int get() = size - 1
public inline fun ShortArray.any(): Boolean = size > 0
public inline fun ShortArray.none(): Boolean = size == 0
public inline fun ShortArray.count(): Int = size
public inline operator fun ShortArray.contains(element: Short): Boolean = asList().contains(element)

@get:GoIntrinsic("len(\$0) - 1")
public val IntArray.lastIndex: Int get() = size - 1
public inline fun IntArray.any(): Boolean = size > 0
public inline fun IntArray.none(): Boolean = size == 0
public inline fun IntArray.count(): Int = size
public inline operator fun IntArray.contains(element: Int): Boolean = asList().contains(element)

@get:GoIntrinsic("len(\$0) - 1")
public val LongArray.lastIndex: Int get() = size - 1
public inline fun LongArray.any(): Boolean = size > 0
public inline fun LongArray.none(): Boolean = size == 0
public inline fun LongArray.count(): Int = size
public inline operator fun LongArray.contains(element: Long): Boolean = asList().contains(element)

@get:GoIntrinsic("len(\$0) - 1")
public val FloatArray.lastIndex: Int get() = size - 1
public inline fun FloatArray.any(): Boolean = size > 0
public inline fun FloatArray.none(): Boolean = size == 0
public inline fun FloatArray.count(): Int = size
public inline operator fun FloatArray.contains(element: Float): Boolean = asList().contains(element)

@get:GoIntrinsic("len(\$0) - 1")
public val DoubleArray.lastIndex: Int get() = size - 1
public inline fun DoubleArray.any(): Boolean = size > 0
public inline fun DoubleArray.none(): Boolean = size == 0
public inline fun DoubleArray.count(): Int = size
public inline operator fun DoubleArray.contains(element: Double): Boolean = asList().contains(element)

// P-498 (PH-014, PH-017): `getOrNull` and `zipWithNext` of an array, the `List` code over `asList()`.

public inline fun <T> Array<out T>.zipWithNext(): List<Pair<T, T>> = asList().zipWithNext()
public inline fun <T, R> Array<out T>.zipWithNext(transform: (a: T, b: T) -> R): List<R> = asList().zipWithNext(transform)
public inline fun BooleanArray.zipWithNext(): List<Pair<Boolean, Boolean>> = asList().zipWithNext()
public inline fun <R> BooleanArray.zipWithNext(transform: (a: Boolean, b: Boolean) -> R): List<R> = asList().zipWithNext(transform)
public inline fun CharArray.zipWithNext(): List<Pair<Char, Char>> = asList().zipWithNext()
public inline fun <R> CharArray.zipWithNext(transform: (a: Char, b: Char) -> R): List<R> = asList().zipWithNext(transform)
public inline fun ByteArray.zipWithNext(): List<Pair<Byte, Byte>> = asList().zipWithNext()
public inline fun <R> ByteArray.zipWithNext(transform: (a: Byte, b: Byte) -> R): List<R> = asList().zipWithNext(transform)
public inline fun ShortArray.zipWithNext(): List<Pair<Short, Short>> = asList().zipWithNext()
public inline fun <R> ShortArray.zipWithNext(transform: (a: Short, b: Short) -> R): List<R> = asList().zipWithNext(transform)
public inline fun IntArray.zipWithNext(): List<Pair<Int, Int>> = asList().zipWithNext()
public inline fun <R> IntArray.zipWithNext(transform: (a: Int, b: Int) -> R): List<R> = asList().zipWithNext(transform)
public inline fun LongArray.zipWithNext(): List<Pair<Long, Long>> = asList().zipWithNext()
public inline fun <R> LongArray.zipWithNext(transform: (a: Long, b: Long) -> R): List<R> = asList().zipWithNext(transform)
public inline fun FloatArray.zipWithNext(): List<Pair<Float, Float>> = asList().zipWithNext()
public inline fun <R> FloatArray.zipWithNext(transform: (a: Float, b: Float) -> R): List<R> = asList().zipWithNext(transform)
public inline fun DoubleArray.zipWithNext(): List<Pair<Double, Double>> = asList().zipWithNext()
public inline fun <R> DoubleArray.zipWithNext(transform: (a: Double, b: Double) -> R): List<R> = asList().zipWithNext(transform)

// ------------------------------------------------------------ functions that give an array (P-503)

/** The array as a list over the same memory (`IntArray.asList()`, `Array<T>.asList()`, ...). */
@GoIntrinsic("\$0")
public fun <T> ArraySource<T>.asList(): List<T>

/** A copy in the reverse order. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ReversedArray(\$0)")
public fun <A : ArraySource<*>> A.reversedArray(): A

/** The elements at [indices] as a new array; the range is written at the call, as for [slice]. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SliceRange(\$0, \$1)")
public fun <A : ArraySource<*>> A.sliceArray(indices: kotlin.ranges.IntRange): A

/** The elements in a new array of type [Array]. */
public inline fun <T> ArraySource<T>.toTypedArray(): Array<T> = asList().toTypedArray()

/** The lists of an array of arrays, one after the other. */
public inline fun <T> ArraySource<ArraySource<T>>.flatten(): List<T> = asList().flatMap { it.asList() }

/** Pairs with the elements of another array, as many as the shorter one has. */
public inline infix fun <T, R> ArraySource<T>.zip(other: ArraySource<R>): List<Pair<T, R>> = asList().zip(other.asList())
public inline fun <T, R, V> ArraySource<T>.zip(other: ArraySource<R>, transform: (a: T, b: R) -> V): List<V> = asList().zip(other.asList(), transform)
public inline infix fun <T, R> Iterable<T>.zip(other: ArraySource<R>): List<Pair<T, R>> = zip(other.asList())

@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+1), \$0...), \$1)")
public operator fun BooleanArray.plus(element: Boolean): BooleanArray
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+len(\$1)), \$0...), \$1...)")
public operator fun BooleanArray.plus(elements: BooleanArray): BooleanArray
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+len(\$1)), \$0...), \$1...)")
public operator fun BooleanArray.plus(elements: Collection<Boolean>): BooleanArray
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+1), \$0...), \$1)")
public operator fun CharArray.plus(element: Char): CharArray
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+len(\$1)), \$0...), \$1...)")
public operator fun CharArray.plus(elements: CharArray): CharArray
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+len(\$1)), \$0...), \$1...)")
public operator fun CharArray.plus(elements: Collection<Char>): CharArray
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedOrdered(\$0)")
public fun CharArray.sortedArray(): CharArray
public inline fun CharArray.sortedArrayDescending(): CharArray {
    val result = copyOf()
    result.sortDescending()
    return result
}

@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+len(\$1)), \$0...), \$1...)")
public operator fun ByteArray.plus(elements: Collection<Byte>): ByteArray
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedOrdered(\$0)")
public fun ByteArray.sortedArray(): ByteArray
public inline fun ByteArray.sortedArrayDescending(): ByteArray {
    val result = copyOf()
    result.sortDescending()
    return result
}

@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+1), \$0...), \$1)")
public operator fun ShortArray.plus(element: Short): ShortArray
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+len(\$1)), \$0...), \$1...)")
public operator fun ShortArray.plus(elements: ShortArray): ShortArray
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+len(\$1)), \$0...), \$1...)")
public operator fun ShortArray.plus(elements: Collection<Short>): ShortArray
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedOrdered(\$0)")
public fun ShortArray.sortedArray(): ShortArray
public inline fun ShortArray.sortedArrayDescending(): ShortArray {
    val result = copyOf()
    result.sortDescending()
    return result
}

@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+1), \$0...), \$1)")
public operator fun IntArray.plus(element: Int): IntArray
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+len(\$1)), \$0...), \$1...)")
public operator fun IntArray.plus(elements: IntArray): IntArray
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+len(\$1)), \$0...), \$1...)")
public operator fun IntArray.plus(elements: Collection<Int>): IntArray
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedOrdered(\$0)")
public fun IntArray.sortedArray(): IntArray
public inline fun IntArray.sortedArrayDescending(): IntArray {
    val result = copyOf()
    result.sortDescending()
    return result
}

@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+1), \$0...), \$1)")
public operator fun LongArray.plus(element: Long): LongArray
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+len(\$1)), \$0...), \$1...)")
public operator fun LongArray.plus(elements: LongArray): LongArray
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+len(\$1)), \$0...), \$1...)")
public operator fun LongArray.plus(elements: Collection<Long>): LongArray
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedOrdered(\$0)")
public fun LongArray.sortedArray(): LongArray
public inline fun LongArray.sortedArrayDescending(): LongArray {
    val result = copyOf()
    result.sortDescending()
    return result
}

@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+1), \$0...), \$1)")
public operator fun FloatArray.plus(element: Float): FloatArray
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+len(\$1)), \$0...), \$1...)")
public operator fun FloatArray.plus(elements: FloatArray): FloatArray
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+len(\$1)), \$0...), \$1...)")
public operator fun FloatArray.plus(elements: Collection<Float>): FloatArray
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Sorted(\$0)")
public fun FloatArray.sortedArray(): FloatArray
public inline fun FloatArray.sortedArrayDescending(): FloatArray {
    val result = copyOf()
    result.sortDescending()
    return result
}

@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+1), \$0...), \$1)")
public operator fun DoubleArray.plus(element: Double): DoubleArray
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+len(\$1)), \$0...), \$1...)")
public operator fun DoubleArray.plus(elements: DoubleArray): DoubleArray
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+len(\$1)), \$0...), \$1...)")
public operator fun DoubleArray.plus(elements: Collection<Double>): DoubleArray
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Sorted(\$0)")
public fun DoubleArray.sortedArray(): DoubleArray
public inline fun DoubleArray.sortedArrayDescending(): DoubleArray {
    val result = copyOf()
    result.sortDescending()
    return result
}

@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+1), \$0...), \$1)")
public operator fun <T> Array<T>.plus(element: T): Array<T>
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+len(\$1)), \$0...), \$1...)")
public operator fun <T> Array<T>.plus(elements: Array<out T>): Array<T>
/** `shapes + squares`, whose Go arrays have different element types: the compiler calls it in place of `plus` (P-873). */
@PublishedApi
internal inline fun <T> Array<T>.plusEach(elements: Array<out T>): Array<T> {
    val added = mutableListOf<T>()
    for (x in elements) {
        added.add(x)
    }
    return plus(added)
}
@GoIntrinsic("append(append(make(\$R, 0, len(\$0)+len(\$1)), \$0...), \$1...)")
public operator fun <T> Array<T>.plus(elements: Collection<T>): Array<T>

// P-873: the collections of Kotlin that are no Go slice; without a form of its own each would be one element of an `Array<Any>`
public inline operator fun <T> Array<T>.plus(elements: Set<T>): Array<T> = plus(elements.toList())
public inline operator fun <T> Array<T>.plus(elements: kotlin.collections.SetLike<T>): Array<T> = plus(elements.toList())
public inline operator fun <T> Array<T>.plus(elements: kotlin.collections.LinkedValues<out T>): Array<T> = plus(elements.toList())
public inline operator fun <T> Array<T>.plus(elements: kotlin.collections.ArrayDeque<out T>): Array<T> = plus(elements.toList())
public inline fun <T> Array<T>.plusElement(element: T): Array<T> = plus(element)
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SortedOrdered(\$0)", unorderedTarget = "`github.com/CaspianVahagn/gokotlin/rt`.Sorted(\$0)")
public fun <T : Comparable<T>> Array<T>.sortedArray(): Array<T>
public inline fun <T : Comparable<T>> Array<T>.sortedArrayDescending(): Array<T> {
    val result = copyOf()
    result.sortDescending()
    return result
}

// ------------------------------------------------------------ a receiver that may be null (P-672), as in Kotlin

/** True for null and for an array without elements. */
public inline fun Array<*>?.isNullOrEmpty(): Boolean {
    kotlin.contracts.contract { returns(false) implies (this@isNullOrEmpty != null) }
    return this == null || this.isEmpty()
}

/** The array, or an empty one for null. */
public inline fun <reified T> Array<out T>?.orEmpty(): Array<out T> = this ?: newArray<T>(0)

/** Also for null: two null arrays are equal, a null one equals no other. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.EqualsNulls(\$0, \$1, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll)")
public infix fun <T> Array<out T>?.contentEquals(other: Array<out T>?): Boolean

/** `[a, b]`, or `null`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToStringNull(\$0)")
public fun <T> Array<out T>?.contentToString(): String

/** As [contentEquals], with arrays inside compared by their elements too. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.EqualsNulls(\$0, \$1, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll)")
public infix fun <T> Array<out T>?.contentDeepEquals(other: Array<out T>?): Boolean

/** As [contentToString], with arrays inside written by their elements too. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToStringNull(\$0)")
public fun <T> Array<out T>?.contentDeepToString(): String

/** As `contentHashCode`, with arrays inside hashed by their elements too. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.HashCodeNull(\$0)")
public fun <T> Array<out T>?.contentDeepHashCode(): Int

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.EqualsNulls(\$0, \$1, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll)")
public infix fun BooleanArray?.contentEquals(other: BooleanArray?): Boolean
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToStringNull(\$0)")
public fun BooleanArray?.contentToString(): String
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.EqualsNulls(\$0, \$1, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll)")
public infix fun CharArray?.contentEquals(other: CharArray?): Boolean
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToStringNull(\$0)")
public fun CharArray?.contentToString(): String
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.EqualsNulls(\$0, \$1, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll)")
public infix fun ByteArray?.contentEquals(other: ByteArray?): Boolean
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToStringNull(\$0)")
public fun ByteArray?.contentToString(): String
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.EqualsNulls(\$0, \$1, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll)")
public infix fun ShortArray?.contentEquals(other: ShortArray?): Boolean
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToStringNull(\$0)")
public fun ShortArray?.contentToString(): String
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.EqualsNulls(\$0, \$1, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll)")
public infix fun IntArray?.contentEquals(other: IntArray?): Boolean
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToStringNull(\$0)")
public fun IntArray?.contentToString(): String
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.EqualsNulls(\$0, \$1, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll)")
public infix fun LongArray?.contentEquals(other: LongArray?): Boolean
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToStringNull(\$0)")
public fun LongArray?.contentToString(): String
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.EqualsNulls(\$0, \$1, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll)")
public infix fun FloatArray?.contentEquals(other: FloatArray?): Boolean
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToStringNull(\$0)")
public fun FloatArray?.contentToString(): String
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.EqualsNulls(\$0, \$1, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll, `github.com/CaspianVahagn/gokotlin/rt`.NullsAll)")
public infix fun DoubleArray?.contentEquals(other: DoubleArray?): Boolean
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ToStringNull(\$0)")
public fun DoubleArray?.contentToString(): String
