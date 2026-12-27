// P-767, P-768: a tuple with a type parameter and an entry whose part has no conversion in a copy are reported, not a panic at run time
fun <T> pair(p: Pair<T, List<T>>): Pair<T, Iterable<T>> = p
fun <T> pairs(xs: List<Pair<T, List<T>>>): List<Pair<T, Iterable<T>>> = xs.map<Pair<T, List<T>>, Pair<T, Iterable<T>>> { it }
fun <T> pairList(xs: List<Pair<T, List<T>>>): Collection<Pair<T, Iterable<T>>> = xs
fun entry(e: Map.Entry<Int, List<Int>>): Map.Entry<Int, Iterable<Int>> = e
fun entries(m: Map<Int, List<Int>>): Collection<Map.Entry<Int, Iterable<Int>>> = m.entries

fun main() {
    println(pair(1 to listOf(1)))
}
