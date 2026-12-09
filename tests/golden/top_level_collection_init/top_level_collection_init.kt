// P-144: top-level property initializers with inline collection calls; a pure chain is one loop, a chain with an effect keeps Kotlin's order
var trace = ""

fun note(x: Int): Int {
    trace += x
    return x
}

val xs = listOf(1, 2, 3, 4)
val doubled = listOf(1, 2).map { it * 2 }
val evenSquares = xs.filter { it % 2 == 0 }.map { it * it }
val total = xs.filter { it > 1 }.map { it * 3 }.sum()
val afterDoubled = doubled.map { it + total }
val noted = xs.map { note(it) }.filter { it > 2 }.map { it + 1 }
val firstBig = xs.map { it * 10 }.first { it > 15 }

fun main() {
    println(doubled)
    println(evenSquares)
    println(total)
    println(afterDoubled)
    println(noted)
    println(trace)
    println(firstBig)
}
