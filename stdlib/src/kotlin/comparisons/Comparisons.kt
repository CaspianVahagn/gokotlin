@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.comparisons

import gokotlin.internal.GoIntrinsic

// `maxOf` / `minOf` of numbers are Go's builtins `max` / `min` (Go 1.21; P-344, MK-33). They agree with Kotlin on every input: for
// `Double` / `Float` a NaN operand gives NaN, and -0.0 is less than 0.0 (`maxOf(0.0, -0.0)` is 0.0, `minOf(0.0, -0.0)` is -0.0), as
// Kotlin's `Math.max` / `Math.min`. Every argument is evaluated exactly once, left to right (IntrinsicLowering).

@GoIntrinsic("max(\$0, \$1)")
public fun maxOf(a: Int, b: Int): Int

@GoIntrinsic("min(\$0, \$1)")
public fun minOf(a: Int, b: Int): Int

@GoIntrinsic("max(\$0, \$1)")
public fun maxOf(a: Long, b: Long): Long

@GoIntrinsic("min(\$0, \$1)")
public fun minOf(a: Long, b: Long): Long

@GoIntrinsic("max(\$0, \$1)")
public fun maxOf(a: Short, b: Short): Short

@GoIntrinsic("min(\$0, \$1)")
public fun minOf(a: Short, b: Short): Short

@GoIntrinsic("max(\$0, \$1)")
public fun maxOf(a: Byte, b: Byte): Byte

@GoIntrinsic("min(\$0, \$1)")
public fun minOf(a: Byte, b: Byte): Byte

@GoIntrinsic("max(\$0, \$1)")
public fun maxOf(a: Double, b: Double): Double

@GoIntrinsic("min(\$0, \$1)")
public fun minOf(a: Double, b: Double): Double

@GoIntrinsic("max(\$0, \$1)")
public fun maxOf(a: Float, b: Float): Float

@GoIntrinsic("min(\$0, \$1)")
public fun minOf(a: Float, b: Float): Float

@GoIntrinsic("max(\$0, \$1, \$2)")
public fun maxOf(a: Int, b: Int, c: Int): Int

@GoIntrinsic("min(\$0, \$1, \$2)")
public fun minOf(a: Int, b: Int, c: Int): Int

@GoIntrinsic("max(\$0, \$1, \$2)")
public fun maxOf(a: Long, b: Long, c: Long): Long

@GoIntrinsic("min(\$0, \$1, \$2)")
public fun minOf(a: Long, b: Long, c: Long): Long

@GoIntrinsic("max(\$0, \$1, \$2)")
public fun maxOf(a: Double, b: Double, c: Double): Double

@GoIntrinsic("min(\$0, \$1, \$2)")
public fun minOf(a: Double, b: Double, c: Double): Double

@GoIntrinsic("max(\$0, \$1, \$2)")
public fun maxOf(a: Float, b: Float, c: Float): Float

@GoIntrinsic("min(\$0, \$1, \$2)")
public fun minOf(a: Float, b: Float, c: Float): Float

// Any other `Comparable` (`String`, `Char`, the unsigned numbers, a user class) compares with `compareTo`; on a tie the first
// argument is the result, as in Kotlin (`a >= b` / `a <= b`).

public inline fun <T : Comparable<T>> maxOf(a: T, b: T): T = if (a >= b) a else b

public inline fun <T : Comparable<T>> minOf(a: T, b: T): T = if (a <= b) a else b

/** The larger of [a] and [b] by [comparator]; the first of equal ones (P-530). */
public inline fun <T> maxOf(a: T, b: T, comparator: Comparator<in T>): T = if (comparator.compare(a, b) >= 0) a else b

/** The smaller of [a] and [b] by [comparator]; the first of equal ones. */
public inline fun <T> minOf(a: T, b: T, comparator: Comparator<in T>): T = if (comparator.compare(a, b) <= 0) a else b

/** The largest of [a], [b] and [c] by [comparator]. */
public inline fun <T> maxOf(a: T, b: T, c: T, comparator: Comparator<in T>): T = maxOf(a, maxOf(b, c, comparator), comparator)

/** The smallest of [a], [b] and [c] by [comparator]. */
public inline fun <T> minOf(a: T, b: T, c: T, comparator: Comparator<in T>): T = minOf(a, minOf(b, c, comparator), comparator)
