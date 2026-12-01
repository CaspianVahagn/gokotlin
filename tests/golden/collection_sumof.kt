fun main() {
    val xs = listOf(1, 2, 3)
    println(xs.sumOf { it * 2 })
    println(xs.sumOf { it + 10 })
}
