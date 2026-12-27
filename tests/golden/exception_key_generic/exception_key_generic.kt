// P-729: a stdlib exception as the key of a generic declaration that shows its set: an rt.HashSet for the concrete type, a Go map for T
fun <T> uniq(xs: List<T>): Set<T> = xs.toSet()
class Bag<T> {
    val seen = mutableSetOf<T>()
}
fun main() {
    val e = IllegalStateException("a")
    println(uniq<Exception>(listOf(e, e)).size)
    println(Bag<Exception>().seen.size)
}
