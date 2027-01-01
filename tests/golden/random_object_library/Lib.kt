package lib

import kotlin.random.Random

// P-885: the type of the object `Random` in the header of a library
val source = Random

fun sources() = listOf(Random)

class Dice(val random: Random.Default = Random) {
    fun roll() = random.nextInt(1)
}

inline fun <K> group(xs: List<String>, key: (String) -> K): Map<K, List<Int>> = xs.groupByTo(mutableMapOf<K, MutableList<Int>>(), { key(it) }, { it.length }).mapValues { it.value.toList() }

fun isDefault(x: Any) = x is Random.Default
