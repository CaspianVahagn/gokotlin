@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT")

package kotlin.random

import gokotlin.internal.GoIntrinsic

// P-503: `Random` is the Go `*rt.Random` (rt/random.go), on math/rand/v2. A seeded one gives the same numbers in every run, other ones than Kotlin/JVM.

/** A source of random numbers: [Random.Default] (also written `Random`), or one made by `Random(seed)`. */
public abstract class Random private constructor() {
    @GoIntrinsic("\$0.Int()")
    public fun nextInt(): Int
    @GoIntrinsic("\$0.IntBetween(0, \$1)")
    public fun nextInt(until: Int): Int
    @GoIntrinsic("\$0.IntBetween(\$1, \$2)")
    public fun nextInt(from: Int, until: Int): Int
    @GoIntrinsic("\$0.Long()")
    public fun nextLong(): Long
    @GoIntrinsic("\$0.LongBetween(0, \$1)")
    public fun nextLong(until: Long): Long
    @GoIntrinsic("\$0.LongBetween(\$1, \$2)")
    public fun nextLong(from: Long, until: Long): Long
    @GoIntrinsic("\$0.Bool()")
    public fun nextBoolean(): Boolean
    @GoIntrinsic("\$0.Double()")
    public fun nextDouble(): Double
    @GoIntrinsic("\$0.DoubleBetween(0, \$1)")
    public fun nextDouble(until: Double): Double
    @GoIntrinsic("\$0.DoubleBetween(\$1, \$2)")
    public fun nextDouble(from: Double, until: Double): Double
    @GoIntrinsic("\$0.Float()")
    public fun nextFloat(): Float
    @GoIntrinsic("\$0.Bytes(\$1)")
    public fun nextBytes(size: Int): ByteArray
    @GoIntrinsic("\$0.Fill(\$1)")
    public fun nextBytes(array: ByteArray): ByteArray

    /** The shared source, safe for goroutines. */
    public companion object Default : Random()
}

/** `Random.Default` as a value; the compiler calls it. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.DefaultRandom")
@PublishedApi
internal fun defaultRandom(): Random

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewRandom(int64(\$0))")
public fun Random(seed: Int): Random

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewRandom(int64(\$0))")
public fun Random(seed: Long): Random

/** An element of [range]; an empty one throws IllegalArgumentException. */
public inline fun Random.nextInt(range: kotlin.ranges.IntRange): Int = randomInRange(this, range.first, range.last)

/** An element of [range]; an empty one throws IllegalArgumentException. */
public inline fun Random.nextLong(range: kotlin.ranges.LongRange): Long = randomInRange(this, range.first, range.last)

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.RandomInRange(\$0, \$1, \$2)")
@PublishedApi
internal fun <T> randomInRange(random: Random, first: T, last: T): T

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.RandomOfRange(\$0, \$1, \$2)")
@PublishedApi
internal fun <T> randomOfRange(random: Random, first: T, last: T): T

