@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.ranges

import gokotlin.internal.GoIntrinsic

// P-123 (Q435): the collection functions of a range (`(1..5).map { }`, `(0 until n).toList()`, `(1..10 step 2).filter { }`) are counting loops. They are those of `Iterable`
// (P-497, kotlin.collections); a range is never a value: ReturnableBlocks puts the range expression into the `for` of the inlined body, ForLoopsLowering makes the Go loop. Here are
// the helpers that the compiler calls for the size, the last element and the iterator of a range.

/** Marker: ForLoopsLowering replaces `progressionCount(a..b)` by the number of elements of the range written there ([rangeCap], or a constant); the capacity of a fused chain. */
public fun progressionCount(p: IntProgression): Int

/** `rt.RangeLen`: the number of elements from [first] to [last] by [step] (negative: downwards), 0 when empty; also `count()` of a range value (P-440). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.RangeLen(\$0, \$1, \$2)")
public fun rangeLen(first: Int, last: Int, step: Int): Int
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.RangeLen(\$0, \$1, \$2)")
public fun rangeLen(first: Long, last: Long, step: Long): Int
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.RangeLen(\$0, \$1, \$2)")
public fun rangeLen(first: Char, last: Char, step: Int): Int

/**
 * P-440: `rt.ProgressionLast`, Kotlin's `getProgressionLastElement`: the last element of [first], [first] + [step], ... that does not pass [last] ([step] < 0: downwards).
 * RangeValueLowering calls it for `last` of a stepped range whose bounds are not constants (`(0 until n step 3).last`); [step] is a constant there.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ProgressionLast(\$0, \$1, \$2)")
public fun progressionLast(first: Int, last: Int, step: Int): Int
// the Go type is named: with bounds that are constant expressions (`Long.MAX_VALUE - 10`) Go would infer `int`
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ProgressionLast[int64](\$0, \$1, \$2)")
public fun progressionLast(first: Long, last: Long, step: Long): Long
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ProgressionLast(\$0, \$1, \$2)")
public fun progressionLast(first: Char, last: Char, step: Int): Char

/**
 * P-649: `first`, `last` and `count()` of [first] `until` [end] when [end] is a variable that may hold the smallest value of its type, for which Kotlin makes the empty range `1..0`:
 * `rt.UntilFirst`, `rt.UntilLast`, `rt.UntilLen`. RangeValueLowering calls them; a size or a constant needs none of them.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.UntilFirst(\$0, \$1)")
public fun untilFirst(first: Int, end: Int): Int
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.UntilFirst[int64](\$0, \$1)")
public fun untilFirst(first: Long, end: Long): Long
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.UntilFirstChar(\$0, \$1)")
public fun untilFirst(first: Char, end: Char): Char
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.UntilLast(\$0)")
public fun untilLast(end: Int): Int
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.UntilLast(\$0)")
public fun untilLast(end: Long): Long
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.UntilLastChar(\$0)")
public fun untilLast(end: Char): Char
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.UntilLen(\$0, \$1, \$2)")
public fun untilLen(first: Int, end: Int, step: Int): Int
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.UntilLen(\$0, \$1, \$2)")
public fun untilLen(first: Long, end: Long, step: Long): Int
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.UntilLen(\$0, \$1, \$2)")
public fun untilLen(first: Char, end: Char, step: Int): Int

/**
 * P-497: marker, the number of elements of [source] when it is known without a walk, for the room a result reserves (`result.ensureCapacity(sizeHint(this))`): `len` of a list, a set or the map
 * behind a view, `rt.RangeCap` of a range; the `ensureCapacity` of any other source is dropped (ReturnableBlocks, ForLoopsLowering).
 */
@PublishedApi
internal fun sizeHint(source: Iterable<*>): Int

/** P-497: [rangeLen] for a capacity: a very long range reserves no more than `rt.RangeCap` allows. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.RangeCap(\$0, \$1, \$2)")
public fun rangeCap(first: Int, last: Int, step: Int): Int
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.RangeCap(\$0, \$1, \$2)")
public fun rangeCap(first: Long, last: Long, step: Long): Int

/** P-497: `rt.RangeIterator`, what `iterator()` of a range is (the other side of a `zip`); the compiler calls it. [step] is a constant. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.RangeIterator[\$T0](\$0, \$1, \$2)")
public fun <T> rangeIterator(first: T, last: T, step: Int): Iterator<T>
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.UntilIterator[\$T0](\$0, \$1, \$2)")
public fun <T> untilIterator(first: T, end: T, step: Int): Iterator<T>
