// collection components of a tuple that keep their Go type, or go into `Any`, are widened (P-194: a collection component of another Go type is a
// diagnostic, golden pair_map_widen_unsupported); a class of the user's code that implements Iterable is its pointer, which the interface takes
class Bag(private val xs: List<Int>) : Iterable<Int> {
    override fun iterator(): Iterator<Int> = object : Iterator<Int> {
        var i = 0
        override fun hasNext(): Boolean = i < xs.size
        override fun next(): Int = xs[i++]
    }
}

fun anyOf(p: Pair<List<Int>, MutableList<Int>>): Pair<Any, Any?> = p
fun nullable(p: Pair<List<Int>, Map<String, Int>>): Pair<List<Int>?, Map<String, Int>?> = p
fun collection(p: Pair<List<String>, Set<Int>>): Pair<Collection<String>, Set<Int>?> = p
fun bagOf(p: Pair<Bag, Int>): Pair<Iterable<Int>, Int> = p

fun main() {
    println(anyOf(Pair(listOf(1), mutableListOf(2))))
    println(nullable(Pair(listOf(1), mapOf("a" to 1))))
    println(collection(Pair(listOf("x"), setOf(3))).first.size)
    var sum = 0
    for (x in bagOf(Pair(Bag(listOf(4, 5)), 1)).first) sum += x
    println(sum)
}
