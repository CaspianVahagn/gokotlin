fun render(xs: List<Int>): String {
    var s = "["
    for (i in 0 until xs.size) {
        if (i > 0) {
            s += ", "
        }
        s += xs[i]
    }
    return s + "]"
}

fun main() {
    val words = listOf(1, 2, 3, 4, 5, 6, 7)
    val byRemainder = words.groupBy { it % 3 }
    // the map has no defined order (D14): print the groups in the order of a fixed key list
    for (key in listOf(0, 1, 2)) {
        println("" + key + " " + render(byRemainder.getValue(key)))
    }
    println(byRemainder.size)
    println(emptyList<Int>().groupBy { it }.size)
}
