@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin

// Arrays are Go slices (S1-06): `Array<T>` is `[]T`, `IntArray` is `[]int`. Only what `vararg` needs exists so far: `size`,
// indexing and the `...ArrayOf(...)` literals; constructors with a size, iteration (`for (x in a)`) and the rest come with S2-03.

public class Array<T> private constructor() {
    public val size: Int
    public operator fun get(index: Int): T
    public operator fun set(index: Int, value: T)
}

public class BooleanArray private constructor() {
    public val size: Int
    public operator fun get(index: Int): Boolean
    public operator fun set(index: Int, value: Boolean)
}

public class CharArray private constructor() {
    public val size: Int
    public operator fun get(index: Int): Char
    public operator fun set(index: Int, value: Char)
}

public class ByteArray private constructor() {
    public val size: Int
    public operator fun get(index: Int): Byte
    public operator fun set(index: Int, value: Byte)
}

public class ShortArray private constructor() {
    public val size: Int
    public operator fun get(index: Int): Short
    public operator fun set(index: Int, value: Short)
}

public class IntArray private constructor() {
    public val size: Int
    public operator fun get(index: Int): Int
    public operator fun set(index: Int, value: Int)
}

public class LongArray private constructor() {
    public val size: Int
    public operator fun get(index: Int): Long
    public operator fun set(index: Int, value: Long)
}

public class FloatArray private constructor() {
    public val size: Int
    public operator fun get(index: Int): Float
    public operator fun set(index: Int, value: Float)
}

public class DoubleArray private constructor() {
    public val size: Int
    public operator fun get(index: Int): Double
    public operator fun set(index: Int, value: Double)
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
