fun main() {
    val xs = listOf(-2, 1, 3)
    // each stage is its own loop; the lambda parameter `it` is reused in every stage
    val ys = xs.filter { it > 0 }.map { it * 2 }.filter { it > 2 }
    println(ys.size)
    for (y in ys) {
        println(y)
    }
}
