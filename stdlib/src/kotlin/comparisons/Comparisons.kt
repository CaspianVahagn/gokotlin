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

@GoIntrinsic("max(\$0, \$1, \$2)")
public fun maxOf(a: Short, b: Short, c: Short): Short

@GoIntrinsic("min(\$0, \$1, \$2)")
public fun minOf(a: Short, b: Short, c: Short): Short

@GoIntrinsic("max(\$0, \$1, \$2)")
public fun maxOf(a: Byte, b: Byte, c: Byte): Byte

@GoIntrinsic("min(\$0, \$1, \$2)")
public fun minOf(a: Byte, b: Byte, c: Byte): Byte

// P-669: any number of values. Kotlin has only the `vararg` form from four on; the four-value one is here so that `maxOf(1, 2, 3, 4)` is Go's
// `max(1, 2, 3, 4)`. More values, and an array (`maxOf(a, *rest)`), are a loop.

@GoIntrinsic("max(\$0, \$1, \$2, \$3)")
public fun maxOf(a: Int, b: Int, c: Int, d: Int): Int

@GoIntrinsic("min(\$0, \$1, \$2, \$3)")
public fun minOf(a: Int, b: Int, c: Int, d: Int): Int

@GoIntrinsic("max(\$0, \$1, \$2, \$3)")
public fun maxOf(a: Long, b: Long, c: Long, d: Long): Long

@GoIntrinsic("min(\$0, \$1, \$2, \$3)")
public fun minOf(a: Long, b: Long, c: Long, d: Long): Long

@GoIntrinsic("max(\$0, \$1, \$2, \$3)")
public fun maxOf(a: Short, b: Short, c: Short, d: Short): Short

@GoIntrinsic("min(\$0, \$1, \$2, \$3)")
public fun minOf(a: Short, b: Short, c: Short, d: Short): Short

@GoIntrinsic("max(\$0, \$1, \$2, \$3)")
public fun maxOf(a: Byte, b: Byte, c: Byte, d: Byte): Byte

@GoIntrinsic("min(\$0, \$1, \$2, \$3)")
public fun minOf(a: Byte, b: Byte, c: Byte, d: Byte): Byte

@GoIntrinsic("max(\$0, \$1, \$2, \$3)")
public fun maxOf(a: Double, b: Double, c: Double, d: Double): Double

@GoIntrinsic("min(\$0, \$1, \$2, \$3)")
public fun minOf(a: Double, b: Double, c: Double, d: Double): Double

@GoIntrinsic("max(\$0, \$1, \$2, \$3)")
public fun maxOf(a: Float, b: Float, c: Float, d: Float): Float

@GoIntrinsic("min(\$0, \$1, \$2, \$3)")
public fun minOf(a: Float, b: Float, c: Float, d: Float): Float

public inline fun maxOf(a: Int, vararg other: Int): Int {
    var best = a
    for (e in other) best = maxOf(best, e)
    return best
}

public inline fun minOf(a: Int, vararg other: Int): Int {
    var best = a
    for (e in other) best = minOf(best, e)
    return best
}

public inline fun maxOf(a: Long, vararg other: Long): Long {
    var best = a
    for (e in other) best = maxOf(best, e)
    return best
}

public inline fun minOf(a: Long, vararg other: Long): Long {
    var best = a
    for (e in other) best = minOf(best, e)
    return best
}

public inline fun maxOf(a: Short, vararg other: Short): Short {
    var best = a
    for (e in other) best = maxOf(best, e)
    return best
}

public inline fun minOf(a: Short, vararg other: Short): Short {
    var best = a
    for (e in other) best = minOf(best, e)
    return best
}

public inline fun maxOf(a: Byte, vararg other: Byte): Byte {
    var best = a
    for (e in other) best = maxOf(best, e)
    return best
}

public inline fun minOf(a: Byte, vararg other: Byte): Byte {
    var best = a
    for (e in other) best = minOf(best, e)
    return best
}

public inline fun maxOf(a: Double, vararg other: Double): Double {
    var best = a
    for (e in other) best = maxOf(best, e)
    return best
}

public inline fun minOf(a: Double, vararg other: Double): Double {
    var best = a
    for (e in other) best = minOf(best, e)
    return best
}

public inline fun maxOf(a: Float, vararg other: Float): Float {
    var best = a
    for (e in other) best = maxOf(best, e)
    return best
}

public inline fun minOf(a: Float, vararg other: Float): Float {
    var best = a
    for (e in other) best = minOf(best, e)
    return best
}

// Any other `Comparable` (`String`, `Char`, the unsigned numbers, a user class) compares with `compareTo`; on a tie the first
// argument is the result, as in Kotlin (`a >= b` / `a <= b`).

public inline fun <T : Comparable<T>> maxOf(a: T, b: T): T = if (a >= b) a else b

public inline fun <T : Comparable<T>> minOf(a: T, b: T): T = if (a <= b) a else b

public inline fun <T : Comparable<T>> maxOf(a: T, b: T, c: T): T = maxOf(a, maxOf(b, c))

public inline fun <T : Comparable<T>> minOf(a: T, b: T, c: T): T = minOf(a, minOf(b, c))

public inline fun <T : Comparable<T>> maxOf(a: T, vararg other: T): T {
    var best = a
    for (e in other) best = maxOf(best, e)
    return best
}

public inline fun <T : Comparable<T>> minOf(a: T, vararg other: T): T {
    var best = a
    for (e in other) best = minOf(best, e)
    return best
}

/** The larger of [a] and [b] by [comparator]; the first of equal ones (P-530). */
public inline fun <T> maxOf(a: T, b: T, comparator: Comparator<in T>): T = if (comparator.compare(a, b) >= 0) a else b

/** The smaller of [a] and [b] by [comparator]; the first of equal ones. */
public inline fun <T> minOf(a: T, b: T, comparator: Comparator<in T>): T = if (comparator.compare(a, b) <= 0) a else b

/** The largest of [a], [b] and [c] by [comparator]. */
public inline fun <T> maxOf(a: T, b: T, c: T, comparator: Comparator<in T>): T = maxOf(a, maxOf(b, c, comparator), comparator)

/** The smallest of [a], [b] and [c] by [comparator]. */
public inline fun <T> minOf(a: T, b: T, c: T, comparator: Comparator<in T>): T = minOf(a, minOf(b, c, comparator), comparator)

/** The largest of [a] and [other] by [comparator]; the first of equal ones (P-669). */
public inline fun <T> maxOf(a: T, vararg other: T, comparator: Comparator<in T>): T {
    var best = a
    for (e in other) best = maxOf(best, e, comparator)
    return best
}

/** The smallest of [a] and [other] by [comparator]; the first of equal ones. */
public inline fun <T> minOf(a: T, vararg other: T, comparator: Comparator<in T>): T {
    var best = a
    for (e in other) best = minOf(best, e, comparator)
    return best
}
