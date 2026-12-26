@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin

import gokotlin.internal.GoIntrinsic

// P-503: division that rounds down, the remainder that goes with it, and the bits of an `Int` (64 bit here) and a `Long`. A divisor of 0 panics in Go, which is the
// ArithmeticException of Kotlin.

/** The quotient rounded down: `(-7).floorDiv(2)` is -4. */
public inline fun Int.floorDiv(other: Int): Int {
    var quotient = this / other
    if ((this < 0) != (other < 0) && quotient * other != this) {
        quotient--
    }
    return quotient
}

/** The remainder of [floorDiv], with the sign of [other]: `(-7).mod(3)` is 2. */
public inline fun Int.mod(other: Int): Int {
    var remainder = this % other
    if (remainder != 0 && (remainder < 0) != (other < 0)) {
        remainder += other
    }
    return remainder
}

/** The quotient rounded down: `(-7).floorDiv(2)` is -4. */
public inline fun Long.floorDiv(other: Long): Long {
    var quotient = this / other
    if ((this < 0L) != (other < 0L) && quotient * other != this) {
        quotient--
    }
    return quotient
}

/** The remainder of [floorDiv], with the sign of [other]: `(-7).mod(3)` is 2. */
public inline fun Long.mod(other: Long): Long {
    var remainder = this % other
    if (remainder != 0L && (remainder < 0L) != (other < 0L)) {
        remainder += other
    }
    return remainder
}

/** The remainder with the sign of [other]; NaN when [other] is 0. */
public inline fun Double.mod(other: Double): Double {
    var remainder = this % other
    if (remainder != 0.0 && (remainder < 0.0) != (other < 0.0)) {
        remainder += other
    }
    return remainder
}

/** The remainder with the sign of [other]; NaN when [other] is 0. */
public inline fun Float.mod(other: Float): Float {
    var remainder = this % other
    if (remainder != 0.0F && (remainder < 0.0F) != (other < 0.0F)) {
        remainder += other
    }
    return remainder
}

/** The number of bits that are 1. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CountOneBits(\$0)")
public fun Int.countOneBits(): Int

/** The number of 0 bits below the lowest 1 bit (64 for 0). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CountTrailingZeroBits(\$0)")
public fun Int.countTrailingZeroBits(): Int

/** The number of 0 bits above the highest 1 bit (64 for 0). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CountLeadingZeroBits(\$0)")
public fun Int.countLeadingZeroBits(): Int

/** The highest 1 bit alone, 0 for 0. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.TakeHighestOneBit(\$0)")
public fun Int.takeHighestOneBit(): Int

/** The lowest 1 bit alone, 0 for 0. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.TakeLowestOneBit(\$0)")
public fun Int.takeLowestOneBit(): Int

/** The number of bits that are 1. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CountOneBits(\$0)")
public fun Long.countOneBits(): Int

/** The number of 0 bits below the lowest 1 bit (64 for 0). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CountTrailingZeroBits(\$0)")
public fun Long.countTrailingZeroBits(): Int

/** The number of 0 bits above the highest 1 bit (64 for 0). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CountLeadingZeroBits(\$0)")
public fun Long.countLeadingZeroBits(): Int

/** The highest 1 bit alone, 0 for 0. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.TakeHighestOneBit(\$0)")
public fun Long.takeHighestOneBit(): Long

/** The lowest 1 bit alone, 0 for 0. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.TakeLowestOneBit(\$0)")
public fun Long.takeLowestOneBit(): Long
