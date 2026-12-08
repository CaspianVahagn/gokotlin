fun bound(): Int {
    println("bound")
    return 3
}

fun main() {
    val squares = List(5) { i -> i * i }
    println(squares)
    val names = MutableList(3) { "n$it" }
    names.add("x")
    println(names)
    println((1..5).map { it * 2 })
    println((0 until 4).map { "i$it" })
    println((1..5).toList())
    println((1..10).filter { it % 3 == 0 })
    (1..3).forEach { print("$it ") }
    println()
    println((1..100).sum())
    println((10 downTo 7).toList())
    println((0..10 step 5).map { it })
    val n = 3
    println((1..n).map { it + n })
    println((1L..3L).map { it * 10000000000 })
    // a bound with an effect is evaluated once, although the size hint and the loop both need it
    println((1..bound()).map { it * 10 })
    println(('a'..'e').map { it.code })
}
