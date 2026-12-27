@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED", "VIRTUAL_MEMBER_HIDDEN")

package kotlin.ranges

import kotlin.collections.panicEmptyCollection

// Range and progression types exist only so the frontend can type-check `a..b`, `until`, `downTo`, `step`, `reversed`,
// `x in a..b` and `for (i in ...)`. No Go type is generated for them: ForLoopsLowering turns every `for` over such an
// expression into a counting Go loop and RangeContainsLowering turns `in` into comparisons. P-440: `first`, `last`, `step`,
// `isEmpty()` and `count()` of a range written at the call or kept in a local `val` are computed from its bounds by
// RangeValueLowering (`val r = 0 until n; r.last` is `n - 1`), and so are `==`, `toString()` and the text in a template (P-497). The collection
// functions are those of `Iterable` (Iterables.kt). Any other range used as a value (a parameter, a property, a `var`, an argument) is reported
// as unsupported by the backend.

public open class IntProgression protected constructor() : Iterable<Int> {
    public val first: Int
    public val last: Int
    public val step: Int
    public open fun isEmpty(): Boolean
    public operator fun iterator(): Iterator<Int>
}

public class IntRange private constructor() : IntProgression() {
    public operator fun contains(value: Int): Boolean
}

public open class LongProgression protected constructor() : Iterable<Long> {
    public val first: Long
    public val last: Long
    public val step: Long
    public open fun isEmpty(): Boolean
    public operator fun iterator(): Iterator<Long>
}

public class LongRange private constructor() : LongProgression() {
    public operator fun contains(value: Long): Boolean
}

public open class CharProgression protected constructor() : Iterable<Char> {
    public val first: Char
    public val last: Char
    public val step: Int
    public open fun isEmpty(): Boolean
    public operator fun iterator(): Iterator<Char>
}

public class CharRange private constructor() : CharProgression() {
    public operator fun contains(value: Char): Boolean
}

public infix fun Int.until(to: Int): IntRange
public infix fun Long.until(to: Long): LongRange
public infix fun Char.until(to: Char): CharRange

public infix fun Int.downTo(to: Int): IntProgression
public infix fun Long.downTo(to: Long): LongProgression
public infix fun Char.downTo(to: Char): CharProgression

public infix fun IntProgression.step(step: Int): IntProgression
public infix fun LongProgression.step(step: Long): LongProgression
public infix fun CharProgression.step(step: Int): CharProgression

public fun IntProgression.reversed(): IntProgression
public fun LongProgression.reversed(): LongProgression
public fun CharProgression.reversed(): CharProgression

// P-714: the ranges of two integer types, as in Kotlin: a `LongRange` when one is a `Long`, else an `IntRange`. MixedRangeLowering makes them ranges of that one type.
public infix fun Byte.until(to: Byte): IntRange
public infix fun Byte.until(to: Short): IntRange
public infix fun Byte.until(to: Int): IntRange
public infix fun Byte.until(to: Long): LongRange
public infix fun Short.until(to: Byte): IntRange
public infix fun Short.until(to: Short): IntRange
public infix fun Short.until(to: Int): IntRange
public infix fun Short.until(to: Long): LongRange
public infix fun Int.until(to: Byte): IntRange
public infix fun Int.until(to: Short): IntRange
public infix fun Int.until(to: Long): LongRange
public infix fun Long.until(to: Byte): LongRange
public infix fun Long.until(to: Short): LongRange
public infix fun Long.until(to: Int): LongRange
public infix fun Byte.downTo(to: Byte): IntProgression
public infix fun Byte.downTo(to: Short): IntProgression
public infix fun Byte.downTo(to: Int): IntProgression
public infix fun Byte.downTo(to: Long): LongProgression
public infix fun Short.downTo(to: Byte): IntProgression
public infix fun Short.downTo(to: Short): IntProgression
public infix fun Short.downTo(to: Int): IntProgression
public infix fun Short.downTo(to: Long): LongProgression
public infix fun Int.downTo(to: Byte): IntProgression
public infix fun Int.downTo(to: Short): IntProgression
public infix fun Int.downTo(to: Long): LongProgression
public infix fun Long.downTo(to: Byte): LongProgression
public infix fun Long.downTo(to: Short): LongProgression
public infix fun Long.downTo(to: Int): LongProgression

public operator fun IntRange.contains(value: Byte): Boolean
public operator fun IntRange.contains(value: Short): Boolean
public operator fun IntRange.contains(value: Long): Boolean
public operator fun LongRange.contains(value: Byte): Boolean
public operator fun LongRange.contains(value: Short): Boolean
public operator fun LongRange.contains(value: Int): Boolean

// P-07: the unsigned ranges, the same shells (the lowering walks `a..b` / `until` / `downTo` / `step` of unsigned bounds).
public open class UIntProgression protected constructor() : Iterable<UInt> {
    public val first: UInt
    public val last: UInt
    public val step: Int
    public open fun isEmpty(): Boolean
    public operator fun iterator(): Iterator<UInt>
}

public class UIntRange private constructor() : UIntProgression() {
    public operator fun contains(value: UInt): Boolean
}

public open class ULongProgression protected constructor() : Iterable<ULong> {
    public val first: ULong
    public val last: ULong
    public val step: Long
    public open fun isEmpty(): Boolean
    public operator fun iterator(): Iterator<ULong>
}

public class ULongRange private constructor() : ULongProgression() {
    public operator fun contains(value: ULong): Boolean
}

public infix fun UInt.until(to: UInt): UIntRange
public infix fun ULong.until(to: ULong): ULongRange

public infix fun UInt.downTo(to: UInt): UIntProgression
public infix fun ULong.downTo(to: ULong): ULongProgression

public infix fun UIntProgression.step(step: Int): UIntProgression
public infix fun ULongProgression.step(step: Long): ULongProgression

public fun UIntProgression.reversed(): UIntProgression
public fun ULongProgression.reversed(): ULongProgression

/** `IntRange(1, 5)` is `1..5` (P-497). */
public fun IntRange(start: Int, endInclusive: Int): IntRange

/** `x in 1..5` of a nullable `x` (P-497): false for null. */
public inline operator fun IntRange.contains(element: Int?): Boolean = element != null && contains(element!!)

/** The first element; an empty range throws `NoSuchElementException`, "Progression 5..1 is empty." (P-497). */
public inline fun IntProgression.first(): Int {
    if (isEmpty()) {
        panicEmptyCollection("Progression $this is empty.")
    }
    return first
}

public inline fun IntProgression.firstOrNull(): Int? = if (isEmpty()) null else first

public inline fun IntProgression.last(): Int {
    if (isEmpty()) {
        panicEmptyCollection("Progression $this is empty.")
    }
    return last
}

public inline fun IntProgression.lastOrNull(): Int? = if (isEmpty()) null else last

/** `LongRange(1, 5)` is `1..5` (P-497). */
public fun LongRange(start: Long, endInclusive: Long): LongRange

/** `x in 1..5` of a nullable `x` (P-497): false for null. */
public inline operator fun LongRange.contains(element: Long?): Boolean = element != null && contains(element!!)

/** The first element; an empty range throws `NoSuchElementException`, "Progression 5..1 is empty." (P-497). */
public inline fun LongProgression.first(): Long {
    if (isEmpty()) {
        panicEmptyCollection("Progression $this is empty.")
    }
    return first
}

public inline fun LongProgression.firstOrNull(): Long? = if (isEmpty()) null else first

public inline fun LongProgression.last(): Long {
    if (isEmpty()) {
        panicEmptyCollection("Progression $this is empty.")
    }
    return last
}

public inline fun LongProgression.lastOrNull(): Long? = if (isEmpty()) null else last

/** `CharRange(1, 5)` is `1..5` (P-497). */
public fun CharRange(start: Char, endInclusive: Char): CharRange

/** `x in 1..5` of a nullable `x` (P-497): false for null. */
public inline operator fun CharRange.contains(element: Char?): Boolean = element != null && contains(element!!)

/** The first element; an empty range throws `NoSuchElementException`, "Progression 5..1 is empty." (P-497). */
public inline fun CharProgression.first(): Char {
    if (isEmpty()) {
        panicEmptyCollection("Progression $this is empty.")
    }
    return first
}

public inline fun CharProgression.firstOrNull(): Char? = if (isEmpty()) null else first

public inline fun CharProgression.last(): Char {
    if (isEmpty()) {
        panicEmptyCollection("Progression $this is empty.")
    }
    return last
}

public inline fun CharProgression.lastOrNull(): Char? = if (isEmpty()) null else last

// ------------------------------------------------------------ P-503: ranges of Double, Float, String and any Comparable

// Like the ranges above they are no values in Go: ClosedRangeLowering turns `x in a..b` into comparisons and the reads of a local `val r = a..b` into the bounds.

/** `a..b` of a `Double`, `Float`, `String` or another `Comparable`. */
public interface ClosedRange<T : Comparable<T>> {
    public val start: T
    public val endInclusive: T
    public operator fun contains(value: T): Boolean
    public fun isEmpty(): Boolean
}

/** `a..b` of floating point numbers: empty when `a <= b` is false, so also for a NaN bound. */
public interface ClosedFloatingPointRange<T : Comparable<T>> : ClosedRange<T>

/** `a..<b` of a `Double`, `Float`, `String` or another `Comparable`. */
public interface OpenEndRange<T : Comparable<T>> {
    public val start: T
    public val endExclusive: T
    public operator fun contains(value: T): Boolean
    public fun isEmpty(): Boolean
}

public operator fun <T : Comparable<T>> T.rangeTo(that: T): ClosedRange<T>
public operator fun Double.rangeTo(that: Double): ClosedFloatingPointRange<Double>
public operator fun Float.rangeTo(that: Float): ClosedFloatingPointRange<Float>
public operator fun <T : Comparable<T>> T.rangeUntil(that: T): OpenEndRange<T>
public operator fun Double.rangeUntil(that: Double): OpenEndRange<Double>
public operator fun Float.rangeUntil(that: Float): OpenEndRange<Float>
