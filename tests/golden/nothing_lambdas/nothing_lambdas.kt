// P-849: lambdas over a List, Set or Sequence of `Nothing`, which `mapNotNull { null }` makes; it is always empty
fun <T> use(xs: List<T>, f: (T) -> Int): Int = xs.sumOf { f(it) }

fun length(s: String) = s.length

fun words(s: Sequence<String>): String = s.toList().toString()

fun size(s: Set<String>): Int = s.size

fun none(what: String, f: () -> Any?) = println("$what: " + try { f() } catch (e: NoSuchElementException) { "no element" })

fun lists() {
    val xs = listOf(1, 2).mapNotNull { null }
    println(xs.sortedBy { 1 })
    println(xs.sortedWith { a, b -> 0 })
    println(xs.maxWithOrNull { a, b -> 1 })
    println(xs.asSequence().map { 1 }.toList())
    println(use(xs) { it })
    println(use(xs, ::length))
    println(xs.distinct())
    none("first") { xs.first { true } }
}

fun sequences() {
    // the elements in front of it are still read, once for each use
    val xs = sequenceOf(1, 2).mapNotNull { println("at $it"); null }
    println(xs.filter { true }.toList())
    println(xs.any { true })
    println(xs.map { it.toString() }.toList())
    println(words(xs))
    println((xs + sequenceOf("a")).toList())
    println(xs.sortedBy { 1 }.toList())
    none("maxByOrNull") { xs.maxByOrNull { 1 } }
    none("last") { xs.last { true } }
}

fun sets() {
    val xs = listOf(1, 2).mapNotNull { null }.toSet()
    println(xs)
    println(xs.map { 1 })
    println(xs.any { true })
    println(xs == emptySet<String>())
    println(xs + "a")
    println(setOf("a") + xs)
    println(size(xs))
    none("single") { xs.single { true } }
}

fun main() {
    lists()
    sequences()
    sets()
}
