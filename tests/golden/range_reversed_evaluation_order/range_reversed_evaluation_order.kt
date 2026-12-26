// P-649: `(a..b).reversed()` evaluates `a` before `b`, in a loop and as the other side of a `zip`.
fun f(s: String, n: Int): Int { print("$s "); return n }
fun main() {
    for (i in (f("a", 1) until f("b", 4)).reversed()) print("$i ")
    println()
    for (i in (f("a", 1)..f("b", 4)).reversed()) print("$i ")
    println()
    for (i in (f("a", 4) downTo f("b", 1)).reversed()) print("$i ")
    println()
    val r = (f("a", 1) until f("b", 4)).reversed()
    println("${r.first} ${r.last}")
    println((f("a", 1) until f("b", 4)).reversed().map { it * 2 })
    g()
}
fun g() {
    println(listOf(1, 2, 3).zip((f("a", 1) until f("b", 4)).reversed()))
    println(listOf(1, 2, 3).zip((f("a", 1)..f("b", 4)).reversed()))
    println(listOf(1, 2, 3).zip((1..4).reversed()))
    println(listOf(1, 2, 3).zip(('a' until 'd').reversed()))
}
