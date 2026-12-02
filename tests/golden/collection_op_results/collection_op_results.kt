// Q63: the results of add / remove / removeAt / set / put are values.
fun drain(queue: MutableList<Int>): Int {
    var total = 0
    while (queue.size > 0) {
        val head = queue.removeAt(0)
        total += head
    }
    return total
}

fun unique(words: List<String>): List<String> {
    val seen = mutableSetOf<String>()
    val out = mutableListOf<String>()
    for (w in words) {
        if (seen.add(w)) out.add(w)
    }
    return out
}

fun main() {
    val xs = mutableListOf(10, 20, 30, 40)
    val first = xs.removeAt(0)
    println(first)
    println(xs.removeAt(xs.size - 1))
    val old = xs.set(0, 99)
    println("$old ${xs[0]}")
    val added = xs.add(5)
    println(added)
    println(drain(xs))

    val set = mutableSetOf(1, 2)
    println(set.add(3))
    println(set.add(3))
    println(set.remove(1))
    println(set.remove(1))
    println(set.size)

    val m = mutableMapOf("a" to 1)
    val before = m.put("a", 2)
    val none = m.put("b", 3)
    println(before)
    println(none)
    println(m.remove("a"))
    println(m.remove("zzz"))
    println(m.size)

    println(unique(listOf("x", "y", "x", "z", "y")))

    val grew = xs.addAll(listOf(7, 8))
    val none2 = xs.addAll(emptyList())
    println("$grew $none2 $xs")

    println(m.getValue("b"))
    try {
        println(m.getValue("missing"))
    } catch (e: NoSuchElementException) {
        println(e.message)
    }
}
