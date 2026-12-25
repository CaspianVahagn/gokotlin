// P-502: nullable keys of every receiver, comparators composed, `minWith` / `maxWith` and their forms on an empty collection; keys are compared typed.
enum class Color { RED, GREEN }
data class P(val name: String, val age: Int?)
class Ver(val n: Int) : Comparable<Ver> {
    override fun compareTo(other: Ver): Int = n.compareTo(other.n)
    override fun toString() = "v$n"
}

fun failing(f: () -> Any?) = try { println(f()) } catch (e: NoSuchElementException) { println("NoSuchElementException") }

fun nullableKeys() {
    val xs = listOf(P("b", 2), P("a", null), P("c", 1), P("d", null))
    println(xs.sortedBy { it.age })
    println(xs.sortedByDescending { it.age })
    println(xs.sortedWith(compareBy { it.age }))
    println(xs.sortedWith(compareBy({ it.age }, { it.name })))
    println(listOf(2.5, null, Double.NaN, -0.0, 0.0).map { P(it.toString(), null) }.size)
    println(listOf(1 to 2.5, 2 to null, 3 to Double.NaN, 4 to -0.0, 5 to 0.0).sortedBy { it.second })
    println(listOf(1 to "b", 2 to null, 3 to "a").sortedByDescending { it.second })
    println(listOf(1 to Color.GREEN, 2 to null, 3 to Color.RED).sortedBy { it.second })
    println(listOf(1 to Ver(2), 2 to null, 3 to Ver(1)).sortedBy { it.second })
    println(listOf(1 to 'b', 2 to null, 3 to 'a').sortedBy { it.second })
    val m = mutableListOf(P("x", 3), P("y", null), P("z", 1))
    m.sortBy { it.age }
    println(m)
    m.sortByDescending { it.age }
    println(m)
    println(setOf(P("x", 3), P("y", null)).sortedBy { it.age })
    println(arrayOf(P("x", 3), P("y", null)).sortedBy { it.age })
    println(sequenceOf(P("x", 3), P("y", null)).sortedBy { it.age }.toList())
    println(listOf<P>().sortedBy { it.age })
}

fun orders() {
    println(listOf(Color.GREEN, Color.RED).sortedWith(naturalOrder()))
    println(listOf(Ver(2), Ver(1)).sortedWith(reverseOrder()))
    println(listOf(2.0, Double.NaN, -0.0, 0.0).sortedWith(naturalOrder()))
    println(listOf(3, null, 1).sortedWith(nullsFirst(reverseOrder())))
    println(listOf(3, null, 1).sortedWith(nullsLast(reverseOrder())))
    println(listOf<Int?>(3, null, 1).sortedWith(nullsLast()))
    println(listOf(Ver(3), null, Ver(1)).sortedWith(nullsFirst()))
    val byName = Comparator<P> { a, b -> a.name.compareTo(b.name) }
    println(listOf(P("b", 1), null, P("a", 2)).sortedWith(nullsFirst(byName)))
    println(listOf(P("b", 1), P("a", 2), P("a", 3)).sortedWith(byName.reversed()))
    println(listOf(P("b", 1), P("a", 2), P("a", 3)).sortedWith(byName.thenByDescending { it.age }))
    println(listOf(P("b", 1), P("a", 2), P("a", 3)).sortedWith(byName.thenDescending(compareBy { it.age })))
    println(listOf("bb1", "ab2", "ab1", "aa9").sortedWith(compareBy({ it[0] }, { it[1] }, { it[2] })))
    println(listOf("bb12", "ab21", "ab12", "ab11").sortedWith(compareBy({ it[0] }, { it[1] }, { it[2] }, { it[3] })))
    println(listOf("b", "B", "a", "A", "ab", "Ab", "é", "É", "_", "z").sortedWith(String.CASE_INSENSITIVE_ORDER))
    val ci = String.CASE_INSENSITIVE_ORDER
    println("${ci.compare("abc", "ABC")} ${ci.compare("a", "c")} ${ci.compare("ab", "A")} ${ci.compare("Z", "a") > 0} ${ci.compare("", "")}")
}

fun extremes() {
    val words = listOf("bb", "a", "cc", "d")
    println("${words.maxWith(compareBy { it.length })} ${words.minWith(compareBy { it.length })}")
    println("${words.maxWithOrNull(naturalOrder())} ${words.minWithOrNull(reverseOrder())}")
    println("${words.maxOfWith(naturalOrder()) { it.length }} ${words.minOfWith(reverseOrder()) { it.length }}")
    println("${words.maxOfWithOrNull(naturalOrder()) { it }} ${words.minOfWithOrNull(naturalOrder()) { it }}")
    val none = listOf<String>()
    failing { none.maxWith(naturalOrder()) }
    failing { none.minWith(naturalOrder()) }
    failing { none.maxOfWith(naturalOrder()) { it } }
    failing { none.minOfWith(naturalOrder()) { it } }
    println("${none.maxWithOrNull(naturalOrder())} ${none.minWithOrNull(naturalOrder())} ${none.maxOfWithOrNull(naturalOrder()) { it }} ${none.minOfWithOrNull(naturalOrder()) { it }}")
    println(setOf(1, 5, 2).maxWith(naturalOrder()))
    println(arrayOf(1, 5, 2).minWithOrNull(naturalOrder()))
    println(sequenceOf(1, 5, 2).maxWithOrNull(reverseOrder()))
    println(mapOf("a" to 1, "b" to 2).keys.maxWith(naturalOrder()))
    println(mapOf("a" to 1, "b" to 2).values.minWith(naturalOrder()))
}

fun <T : Comparable<T>> generic(xs: List<T>) = xs.sortedWith(naturalOrder())
fun <T> genericMax(xs: List<T>, c: Comparator<T>) = xs.maxWith(c)

fun main() {
    nullableKeys()
    orders()
    extremes()
    println(generic(listOf(3, 1)))
    println(genericMax(listOf("a", "c", "b"), naturalOrder()))
    val stored: Comparator<Int> = naturalOrder()
    println(stored.compare(1, 2) + stored.reversed().compare(1, 2))
    for (i in 1..2) println(listOf(2, 1, 3).sortedWith(if (i == 1) stored else reverseOrder()))
}
