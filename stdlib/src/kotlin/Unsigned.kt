@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin

import gokotlin.internal.GoIntrinsic

// P-07: the unsigned integers. Like the other primitives their members are bodyless: the backend emits the Go operator or
// conversion (codegen/Operators.kt). `UByte` / `UShort` / `UInt` / `ULong` are the Go `uint8` / `uint16` / `uint` / `uint64`
// (D3). `UInt` is 64 bit like `Int` (D1), so its arithmetic wraps at 2^64, not at 2^32 (docs/dialect.md, Unsigned integers).
// Operands of different unsigned widths promote as Kotlin does (`UByte + UByte` is `UInt`, anything with a `ULong` is `ULong`).
// Signed and unsigned operands never mix (a frontend error), `ushr` does not exist (`shr` of an unsigned value is logical).
// Generated once from a table; edit by hand from here on.

public class UByte private constructor() : Comparable<UByte> {
    public override fun compareTo(other: UByte): Int
    public operator fun compareTo(other: UShort): Int
    public operator fun compareTo(other: UInt): Int
    public operator fun compareTo(other: ULong): Int
    public operator fun plus(other: UByte): UInt
    public operator fun plus(other: UShort): UInt
    public operator fun plus(other: UInt): UInt
    public operator fun plus(other: ULong): ULong
    public operator fun minus(other: UByte): UInt
    public operator fun minus(other: UShort): UInt
    public operator fun minus(other: UInt): UInt
    public operator fun minus(other: ULong): ULong
    public operator fun times(other: UByte): UInt
    public operator fun times(other: UShort): UInt
    public operator fun times(other: UInt): UInt
    public operator fun times(other: ULong): ULong
    public operator fun div(other: UByte): UInt
    public operator fun div(other: UShort): UInt
    public operator fun div(other: UInt): UInt
    public operator fun div(other: ULong): ULong
    public operator fun rem(other: UByte): UInt
    public operator fun rem(other: UShort): UInt
    public operator fun rem(other: UInt): UInt
    public operator fun rem(other: ULong): ULong
    public operator fun inc(): UByte
    public operator fun dec(): UByte
    public infix fun and(other: UByte): UByte
    public infix fun or(other: UByte): UByte
    public infix fun xor(other: UByte): UByte
    public fun inv(): UByte
    public fun toByte(): Byte
    public fun toShort(): Short
    public fun toInt(): Int
    public fun toLong(): Long
    public fun toUByte(): UByte
    public fun toUShort(): UShort
    public fun toUInt(): UInt
    public fun toULong(): ULong
    public fun toFloat(): Float
    public fun toDouble(): Double

    public companion object {
        public const val MIN_VALUE: UByte = 0u
        public const val MAX_VALUE: UByte = 255u
        public const val SIZE_BYTES: Int = 1
        public const val SIZE_BITS: Int = 8
    }
}

public class UShort private constructor() : Comparable<UShort> {
    public operator fun compareTo(other: UByte): Int
    public override fun compareTo(other: UShort): Int
    public operator fun compareTo(other: UInt): Int
    public operator fun compareTo(other: ULong): Int
    public operator fun plus(other: UByte): UInt
    public operator fun plus(other: UShort): UInt
    public operator fun plus(other: UInt): UInt
    public operator fun plus(other: ULong): ULong
    public operator fun minus(other: UByte): UInt
    public operator fun minus(other: UShort): UInt
    public operator fun minus(other: UInt): UInt
    public operator fun minus(other: ULong): ULong
    public operator fun times(other: UByte): UInt
    public operator fun times(other: UShort): UInt
    public operator fun times(other: UInt): UInt
    public operator fun times(other: ULong): ULong
    public operator fun div(other: UByte): UInt
    public operator fun div(other: UShort): UInt
    public operator fun div(other: UInt): UInt
    public operator fun div(other: ULong): ULong
    public operator fun rem(other: UByte): UInt
    public operator fun rem(other: UShort): UInt
    public operator fun rem(other: UInt): UInt
    public operator fun rem(other: ULong): ULong
    public operator fun inc(): UShort
    public operator fun dec(): UShort
    public infix fun and(other: UShort): UShort
    public infix fun or(other: UShort): UShort
    public infix fun xor(other: UShort): UShort
    public fun inv(): UShort
    public fun toByte(): Byte
    public fun toShort(): Short
    public fun toInt(): Int
    public fun toLong(): Long
    public fun toUByte(): UByte
    public fun toUShort(): UShort
    public fun toUInt(): UInt
    public fun toULong(): ULong
    public fun toFloat(): Float
    public fun toDouble(): Double

    public companion object {
        public const val MIN_VALUE: UShort = 0u
        public const val MAX_VALUE: UShort = 65535u
        public const val SIZE_BYTES: Int = 2
        public const val SIZE_BITS: Int = 16
    }
}

public class UInt private constructor() : Comparable<UInt> {
    public operator fun compareTo(other: UByte): Int
    public operator fun compareTo(other: UShort): Int
    public override fun compareTo(other: UInt): Int
    public operator fun compareTo(other: ULong): Int
    public operator fun plus(other: UByte): UInt
    public operator fun plus(other: UShort): UInt
    public operator fun plus(other: UInt): UInt
    public operator fun plus(other: ULong): ULong
    public operator fun minus(other: UByte): UInt
    public operator fun minus(other: UShort): UInt
    public operator fun minus(other: UInt): UInt
    public operator fun minus(other: ULong): ULong
    public operator fun times(other: UByte): UInt
    public operator fun times(other: UShort): UInt
    public operator fun times(other: UInt): UInt
    public operator fun times(other: ULong): ULong
    public operator fun div(other: UByte): UInt
    public operator fun div(other: UShort): UInt
    public operator fun div(other: UInt): UInt
    public operator fun div(other: ULong): ULong
    public operator fun rem(other: UByte): UInt
    public operator fun rem(other: UShort): UInt
    public operator fun rem(other: UInt): UInt
    public operator fun rem(other: ULong): ULong
    public operator fun inc(): UInt
    public operator fun dec(): UInt
    public operator fun rangeTo(other: UInt): kotlin.ranges.UIntRange
    public operator fun rangeUntil(other: UInt): kotlin.ranges.UIntRange
    public infix fun and(other: UInt): UInt
    public infix fun or(other: UInt): UInt
    public infix fun xor(other: UInt): UInt
    public fun inv(): UInt
    public infix fun shl(bitCount: Int): UInt
    public infix fun shr(bitCount: Int): UInt
    public fun toByte(): Byte
    public fun toShort(): Short
    public fun toInt(): Int
    public fun toLong(): Long
    public fun toUByte(): UByte
    public fun toUShort(): UShort
    public fun toUInt(): UInt
    public fun toULong(): ULong
    public fun toFloat(): Float
    public fun toDouble(): Double

    public companion object {
        public const val MIN_VALUE: UInt = 0u
        // 64 bit like Int (D1), and not a constant: the frontend evaluates unsigned conversions of constants at 32 bit
        @get:GoIntrinsic("uint(math.MaxUint)")
        public val MAX_VALUE: UInt
        public const val SIZE_BYTES: Int = 8
        public const val SIZE_BITS: Int = 64
    }
}

public class ULong private constructor() : Comparable<ULong> {
    public operator fun compareTo(other: UByte): Int
    public operator fun compareTo(other: UShort): Int
    public operator fun compareTo(other: UInt): Int
    public override fun compareTo(other: ULong): Int
    public operator fun plus(other: UByte): ULong
    public operator fun plus(other: UShort): ULong
    public operator fun plus(other: UInt): ULong
    public operator fun plus(other: ULong): ULong
    public operator fun minus(other: UByte): ULong
    public operator fun minus(other: UShort): ULong
    public operator fun minus(other: UInt): ULong
    public operator fun minus(other: ULong): ULong
    public operator fun times(other: UByte): ULong
    public operator fun times(other: UShort): ULong
    public operator fun times(other: UInt): ULong
    public operator fun times(other: ULong): ULong
    public operator fun div(other: UByte): ULong
    public operator fun div(other: UShort): ULong
    public operator fun div(other: UInt): ULong
    public operator fun div(other: ULong): ULong
    public operator fun rem(other: UByte): ULong
    public operator fun rem(other: UShort): ULong
    public operator fun rem(other: UInt): ULong
    public operator fun rem(other: ULong): ULong
    public operator fun inc(): ULong
    public operator fun dec(): ULong
    public operator fun rangeTo(other: ULong): kotlin.ranges.ULongRange
    public operator fun rangeUntil(other: ULong): kotlin.ranges.ULongRange
    public infix fun and(other: ULong): ULong
    public infix fun or(other: ULong): ULong
    public infix fun xor(other: ULong): ULong
    public fun inv(): ULong
    public infix fun shl(bitCount: Int): ULong
    public infix fun shr(bitCount: Int): ULong
    public fun toByte(): Byte
    public fun toShort(): Short
    public fun toInt(): Int
    public fun toLong(): Long
    public fun toUByte(): UByte
    public fun toUShort(): UShort
    public fun toUInt(): UInt
    public fun toULong(): ULong
    public fun toFloat(): Float
    public fun toDouble(): Double

    public companion object {
        public const val MIN_VALUE: ULong = 0u
        public const val MAX_VALUE: ULong = 18446744073709551615uL
        public const val SIZE_BYTES: Int = 8
        public const val SIZE_BITS: Int = 64
    }
}
