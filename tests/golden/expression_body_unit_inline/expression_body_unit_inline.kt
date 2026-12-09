// P-143 (B1, Q490): a function whose expression body is an inline call of type Unit is the Go of the block body `{ ... }`
fun each(xs: List<Int>) = xs.forEach { println(it) }
fun chain(xs: List<Int>) = xs.filter { it > 1 }.map { it * 2 }.forEach { println(it) }
fun block(xs: List<Int>) { xs.filter { it > 1 }.map { it * 2 }.forEach { println(it) } }
fun branches(xs: List<Int>): Unit = if (xs.isEmpty()) println("empty") else xs.forEach { println(it) }
fun entries(m: Map<String, Int>) = m.forEach { (k, v) -> println("$k=$v") }
fun times(xs: List<Int>) = repeat(xs.size) { println(xs[it] + 10) }
fun nested(xss: List<List<Int>>) = xss.forEach { xs -> xs.forEach { print(it) }; println() }

fun main() {
    each(listOf(1, 2))
    chain(listOf(1, 2, 3))
    block(listOf(1, 2, 3))
    branches(listOf())
    branches(listOf(7))
    entries(mapOf("a" to 1))
    times(listOf(5, 6))
    nested(listOf(listOf(1, 2), listOf(3)))
}
