fun main() {
    val xs = mutableListOf(1, 2)
    val m = mutableMapOf("a" to 1)
    val byDouble = mutableMapOf<Double, Int>()
    val bySet = setOf(listOf(1))
    println(xs)
    println(m["a"])
    val first = xs.removeAt(0)
    val set = setOf(1).toString()
}
