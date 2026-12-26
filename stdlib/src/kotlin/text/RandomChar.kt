@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

package kotlin.text

import gokotlin.internal.GoIntrinsic
import kotlin.random.Random

// P-503: `random` and the random order; the source is `kotlin.random.Random` (kotlin/random/Random.kt).

@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.RandomRune(\$0, \$1)")
public fun String.random(random: Random): Char

public inline fun String.random(): Char = random(Random)
public inline fun String.randomOrNull(random: Random = Random): Char? = if (isEmpty()) null else random(random)
