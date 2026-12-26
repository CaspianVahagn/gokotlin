@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.collections

import gokotlin.internal.GoIntrinsic
import kotlin.random.Random

// P-503: `random` and the random order; the source is `kotlin.random.Random` (kotlin/random/Random.kt).

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.RandomElement(\$0, \$1)")
public fun <T> List<T>.random(random: Random): T

public inline fun <T> List<T>.random(): T = random(Random)
public inline fun <T> List<T>.randomOrNull(random: Random = Random): T? = if (isEmpty()) null else random(random)
public inline fun <T> Collection<T>.random(random: Random = Random): T = toList().random(random)
public inline fun <T> Collection<T>.randomOrNull(random: Random = Random): T? = toList().randomOrNull(random)
public inline fun <T> ArraySource<T>.random(random: Random = Random): T = asList().random(random)
public inline fun <T> ArraySource<T>.randomOrNull(random: Random = Random): T? = asList().randomOrNull(random)

/** Puts the elements in a random order. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Shuffle(\$0, \$1)", statement = true)
public fun <T> MutableList<T>.shuffle(random: Random)

public inline fun <T> MutableList<T>.shuffle() {
    shuffle(Random)
}

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Shuffle(\$0, \$1)", statement = true)
public fun <T> ArraySource<T>.shuffle(random: Random)

public inline fun <T> ArraySource<T>.shuffle() {
    shuffle(Random)
}

/** A new list with the elements in a random order. */
public inline fun <T> Iterable<T>.shuffled(random: Random = Random): List<T> {
    val result = toMutableList()
    result.shuffle(random)
    return result
}
public inline fun <T> ArraySource<T>.shuffled(random: Random = Random): List<T> = asList().shuffled(random)

/** A set is walked: its elements are copied to a list first. */
public inline fun <T> Set<T>.random(random: Random = Random): T = toList().random(random)
public inline fun <T> Set<T>.randomOrNull(random: Random = Random): T? = toList().randomOrNull(random)
