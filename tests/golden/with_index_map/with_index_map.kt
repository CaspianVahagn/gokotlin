fun main() {
    val xs = listOf("a", "b", "c")
    println(xs.withIndex().map { it.index.toString() + it.value })
    println(xs.withIndex().map { (i, x) -> x + i })
    println(xs.withIndex().filter { it.index > 0 }.map { it.value })
}
