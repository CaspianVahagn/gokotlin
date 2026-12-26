@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.ranges

import gokotlin.internal.GoIntrinsic
import kotlin.random.Random
import kotlin.random.randomOfRange

// P-503: `random` and the random order; the source is `kotlin.random.Random` (kotlin/random/Random.kt).

/** An element of the range; an empty one throws NoSuchElementException. */
public inline fun kotlin.ranges.IntRange.random(random: Random = Random): Int = randomOfRange(random, first, last)
public inline fun kotlin.ranges.IntRange.randomOrNull(random: Random = Random): Int? = if (isEmpty()) null else randomOfRange(random, first, last)

/** An element of the range; an empty one throws NoSuchElementException. */
public inline fun kotlin.ranges.LongRange.random(random: Random = Random): Long = randomOfRange(random, first, last)
public inline fun kotlin.ranges.LongRange.randomOrNull(random: Random = Random): Long? = if (isEmpty()) null else randomOfRange(random, first, last)

/** An element of the range; an empty one throws NoSuchElementException. */
public inline fun kotlin.ranges.CharRange.random(random: Random = Random): Char = randomOfRange(random, first, last)
public inline fun kotlin.ranges.CharRange.randomOrNull(random: Random = Random): Char? = if (isEmpty()) null else randomOfRange(random, first, last)
