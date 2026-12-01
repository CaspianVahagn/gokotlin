fun main() {
    val none = emptyList<Int>()
    println(none.sum())
    println(none.count())
    println(none.any())
    println(none.none())
    println(none.all { it > 0 })
    println(none.any { it > 0 })
    println("[" + none.joinToString("+") + "]")
    // no element: Kotlin throws NoSuchElementException (S4-02); until then this is a Go panic
    println(none.first())
    println("unreachable")
}
