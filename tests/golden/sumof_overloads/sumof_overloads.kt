// Q78: sumOf picks the Int, Long or Double overload from the type of the lambda's result.
class Line(val qty: Int, val price: Double, val big: Long)

fun main() {
    val lines = listOf(Line(2, 1.5, 10000000000L), Line(3, 0.25, 5L))
    val count: Int = lines.sumOf { it.qty }
    val total: Double = lines.sumOf { it.price * it.qty }
    val big: Long = lines.sumOf { it.big }
    println(count)
    println(total)
    println(big)
    println(lines.sumOf { it.qty * 2 })
    println(lines.sumOf { it.qty.toLong() * 3 })
    println(lines.sumOf { 0.5 })
    println(listOf(1, 2, 3).sumOf { it.toDouble() / 2 })
}
