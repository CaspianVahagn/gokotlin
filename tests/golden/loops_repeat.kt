fun main() {
    repeat(3) { println(it) }
    val n = 2
    repeat(n) { i ->
        println("round $i")
    }
    repeat(0) { println("never") }
}
