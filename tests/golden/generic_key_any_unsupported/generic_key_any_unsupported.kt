// P-755: a `T` that is a key is a Go map of `T`, which does not compare the values of an `Any` as `equals` does: refused at the call
data class P(val k: Int)

fun <T> count(xs: List<T>): Int = xs.toSet().size
fun <T> outer(xs: List<T>): Int = count(xs)
fun <T> List<T>.distinctCount(): Int = distinct().size
fun <T> linked(xs: List<T>): Int = LinkedHashSet(xs).size
val <T> List<T>.kinds: Int get() = toSet().size
class Bag<T> { private val seen = mutableSetOf<T>(); fun add(x: T) = seen.add(x) }
open class Base<T> { private val seen = mutableSetOf<T>(); fun add(x: T) = seen.add(x) }
class Sub : Base<Any>()

fun main() {
    val xs = listOf<Any>(P(1), P(1))
    println(count<Any>(xs))
    println(count(listOf(1, "a")))
    println(outer(xs))
    println(xs.distinctCount())
    println(linked(xs))
    println(xs.kinds)
    println(Bag<Any>().add(P(1)))
    val f: (List<Any>) -> Int = ::count
    println(count<Comparable<*>>(listOf(1.5, 1.5)))
    println(count<Number>(listOf(1, 1L)))
    println(count<Any?>(listOf(null, P(1))))
}
