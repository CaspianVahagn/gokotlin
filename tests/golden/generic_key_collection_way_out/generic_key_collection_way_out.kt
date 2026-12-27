// P-756: the ways out that the refusal of a generic key names, and the type arguments that stay
class Key<V>(val value: V)
class ArrayKey(val value: IntArray)
class Plain(val n: Int)

fun <T> count(xs: List<T>): Int = xs.toSet().size
fun <T> first(xs: List<T>): T = xs.first()

fun <T> inList(xs: List<T>): Int {
    val seen = mutableListOf<T>()
    for (x in xs) if (x !in seen) seen.add(x)
    return seen.size
}

fun lists(xs: List<MutableList<Int>>): Int = xs.map { it.toList() }.toSet().size
fun contents(xs: List<IntArray>): Int = xs.map { it.toList() }.toSet().size

fun counted(xs: List<MutableList<Int>>): Int {
    val counts = mutableMapOf<List<Int>, Int>()
    for (x in xs) counts[x.toList()] = (counts[x.toList()] ?: 0) + 1
    return counts.size
}

fun main() {
    val xs = listOf(mutableListOf(1), mutableListOf(1), mutableListOf(), mutableListOf())
    println(lists(xs))
    println(counted(xs))
    println(inList(xs))
    println(inList(listOf(setOf(1), setOf(1), setOf(), setOf())))
    println(inList(listOf(setOf(1.5), setOf(1.5))))
    println(inList(listOf(mapOf("a" to listOf(1)), mapOf("a" to listOf(1)), mapOf())))
    println(inList(listOf(linkedMapOf(1 to 2), linkedMapOf(1 to 2))))
    println(inList(listOf(linkedSetOf(1), linkedSetOf(1))))
    println(inList(listOf(ArrayDeque(listOf(1)), ArrayDeque(listOf(1)))))
    println(inList(listOf<Iterable<Int>>(listOf(1), listOf(1))))
    println(inList(mapOf(1 to listOf(1)).entries.toList() + mapOf(1 to listOf(1)).entries.toList()))
    val s = sequenceOf(1)
    println(inList(listOf(s, s, sequenceOf(1))))
    val f = { n: Int -> n + 1 }
    println(inList(listOf(f, f, { n: Int -> n + 2 })))
    // an array, sequence or function in a class is a key by identity
    val a = ArrayKey(intArrayOf(1))
    println(count(listOf(a, a, ArrayKey(intArrayOf(1)), ArrayKey(intArrayOf()), ArrayKey(intArrayOf()))))
    val k = Key(s)
    println(count(listOf(k, k, Key(s))))
    val g = Key(f)
    println(count(listOf(g, g, Key(f))))
    println(contents(listOf(intArrayOf(1), intArrayOf(1), intArrayOf(), intArrayOf())))
    // these compare in Go as in Kotlin, and a `T` that is no key takes any type
    println(count(mapOf(1 to "a").entries.toList() + mapOf(1 to "a").entries.toList()))
    val p = Plain(1)
    println(count(listOf(p, p, Plain(1))))
    println(first(xs))
    println(first(listOf(setOf(1))))
}
