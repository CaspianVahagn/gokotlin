// P-756: a `T` that is a key is a Go map of `T`, which compares a mutable list by its pointer and a set, map, array or function not at all: refused at the call
value class Tags(val names: Set<String>)

fun <T> count(xs: List<T>): Int = xs.toSet().size
fun <T> outer(xs: List<T>): Int = count(xs)
fun <T> wrapped(xs: List<T>): Int = count(xs.map { mutableListOf(it) })
val <T> List<T>.kinds: Int get() = toSet().size
class Bag<T> { private val seen = mutableSetOf<T>(); fun add(x: T) = seen.add(x) }
open class Base<T> { private val seen = mutableSetOf<T>(); fun add(x: T) = seen.add(x) }
class Sub : Base<IntArray>()
fun next(n: Int): Int = n + 1

fun main() {
    println(count(listOf(mutableListOf(1), mutableListOf(1))))
    println(count(listOf(setOf(1), setOf(1))))
    println(count(listOf(mutableMapOf("a" to 1), mutableMapOf("a" to 1))))
    println(count(listOf(linkedMapOf("a" to 1), linkedMapOf("a" to 1))))
    println(count(listOf(linkedSetOf(1), linkedSetOf(1))))
    println(count(listOf(setOf(1.5), setOf(1.5))))
    println(count(listOf(ArrayDeque(listOf(1)), ArrayDeque(listOf(1)))))
    println(count(listOf<Iterable<Int>>(listOf(1), listOf(1))))
    println(count(mapOf(1 to listOf(1)).entries.toList()))
    println(count(listOf(Tags(setOf("a")), Tags(setOf("a")))))
    println(count(listOf(arrayOf(1), arrayOf(1))))
    println(count(listOf(byteArrayOf(1), byteArrayOf(1))))
    println(count(listOf(::next, ::next)))
    println(count(listOf(sequenceOf(1), sequenceOf(1))))
    println(count(listOf(compareBy<Int> { it }, compareBy<Int> { -it })))
    println(outer(listOf(mutableSetOf(1), mutableSetOf(1))))
    println(listOf(mutableListOf(1), mutableListOf(1)).kinds)
    println(Bag<MutableList<Int>>().add(mutableListOf(1)))
    val f: (List<Set<Int>>) -> Int = ::count
    println(f(listOf(setOf(1), setOf(1))))
}
