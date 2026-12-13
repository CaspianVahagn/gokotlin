// P-258 (Q630): String.toULongOrNull / toULong, arrayListOf, sortedWith on a Set and an Iterable, List.single() / single { }
class Countdown(private var left: Int) : Iterator<Int> {
    override fun hasNext(): Boolean = left > 0
    override fun next(): Int {
        val v = left
        left--
        return v
    }
}

class Down(private val from: Int) : Iterable<Int> {
    override fun iterator(): Iterator<Int> = Countdown(from)
}

fun parse(s: String): String {
    val v = s.toULongOrNull()
    return if (v == null) "null" else v.toString()
}

fun main() {
    // toULongOrNull: a + sign, the largest ULong, one beyond, a - sign, empty, an underscore
    for (s in listOf("+7", "18446744073709551615", "18446744073709551616", "-1", "", "1_0", "+", "007")) {
        println("'" + s + "' -> " + parse(s))
    }
    val big = "18446744073709551615".toULongOrNull()
    if (big != null) {
        println(big == ULong.MAX_VALUE)
    }
    println("42".toULong() + 1uL)
    try {
        "-1".toULong()
    } catch (e: NumberFormatException) {
        println(e.message)
    }

    // arrayListOf: empty and with elements; the result is a MutableList
    val none = arrayListOf<String>()
    println(none.size)
    none.add("x")
    println(none)
    val some = arrayListOf(3, 1, 2)
    some.add(4)
    println(some)

    // sortedWith on a set, on map.keys, on map.values (a Collection) and on an Iterable class
    val set = setOf("pear", "fig", "apple")
    println(set.sortedWith { a, b -> a.compareTo(b) })
    println(set.sortedWith(compareBy { it.length }))
    println(setOf<String>().sortedWith { a, b -> a.compareTo(b) })
    val m = mapOf("b" to 2, "c" to 1, "a" to 3)
    println(m.keys.sortedWith { a, b -> b.compareTo(a) })
    println(m.values.sortedWith { a, b -> a - b })
    println(Down(4).sortedWith { a, b -> a - b })
    val words: Iterable<String> = listOf("bb", "a", "ccc", "dd")
    println(words.sortedWith(compareBy { it.length }))
    println(words)
    // a List still takes the List overload
    println(listOf(3, 1, 2).sortedWith { a, b -> a - b })

    // single(): one, none, two; single { }: one match, none, two
    println(listOf("only").single())
    try {
        emptyList<String>().single()
    } catch (e: NoSuchElementException) {
        println("NoSuchElementException: " + e.message)
    }
    try {
        listOf(1, 2).single()
    } catch (e: IllegalArgumentException) {
        println("IllegalArgumentException: " + e.message)
    }
    val xs = listOf(1, 2, 3, 4)
    println(xs.single { it > 3 })
    try {
        xs.single { it > 9 }
    } catch (e: NoSuchElementException) {
        println("NoSuchElementException: " + e.message)
    }
    var seen = 0
    try {
        xs.single {
            seen++
            it % 2 == 0
        }
    } catch (e: IllegalArgumentException) {
        println("IllegalArgumentException: " + e.message + " after " + seen)
    }
}
