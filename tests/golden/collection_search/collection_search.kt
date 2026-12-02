fun visit(x: Int): Boolean {
    println("visit " + x)
    return x > 3
}

fun main() {
    val xs = listOf(1, 2, 3, 4, 5)

    // the scan stops at the first element that decides the answer (visits 1 to 4 only)
    println(xs.any { visit(it) })
    println(xs.all { it < 3 })
    println(xs.first { it > 2 })
    println(xs.last { it % 2 == 0 })
    println(xs.indexOfFirst { it > 3 })
    println(xs.none { it > 10 })
}
