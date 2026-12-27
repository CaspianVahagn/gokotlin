// P-741: a `T` that is a key is a Go map of `T`, which does not call the `equals` of an exception class: refused where one is below the type argument
class Keyed(val k: Int) : Exception("k") {
    override fun equals(other: Any?) = other is Keyed && other.k == k
    override fun hashCode() = k
}
data class Coded(val code: Int) : IllegalStateException("c")

fun <T> count(xs: List<T>): Int = xs.toSet().size
fun <T> outer(xs: List<T>): Int = count(xs)
class Seen<T> {
    private val seen = mutableSetOf<T>()
    fun add(x: T) = seen.add(x)
}
open class Base<T> { private val seen = mutableSetOf<T>(); fun add(x: T) = seen.add(x) }
class Errors : Base<Exception>()

fun main() {
    println(count<Exception>(listOf(Keyed(1), Keyed(1))))
    println(outer<Throwable>(listOf(Keyed(1))))
    println(Seen<IllegalStateException>().add(Coded(1)))
}
