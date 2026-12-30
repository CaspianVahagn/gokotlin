// P-841: `go build` crashed where a function literal and the body of a loop over a sequence had a label of one name: the names are unique over a function and its literals.
fun last(xs: List<Int>): Int { val f = { xs.last { it > 0 } }; return f() }
fun main() {
    sequenceOf(1, 2).takeWhile { _ -> listOf<String?>("a").last { y -> true } != null }.forEach { s -> val value = sequenceOf("Zoe", "ab").first(); println(value) }
    // the literal after the loop
    sequenceOf(1, 2).forEach { s -> println(sequenceOf("Max", "ab").first() + s) }
    val f = { listOf(1, 2, 3).last { it < 3 } }
    println(f())
    // the labels of the program
    val g = { out@ for (i in 1..3) for (j in 1..3) { if (j == 2) continue@out; if (i == 3) break@out; println("g $i $j") } }
    g()
    for (s in sequenceOf(1, 2, 3)) { out@ for (i in 1..3) for (j in sequenceOf(1, 2)) { if (j == 2) continue@out; if (i == s) break@out; println("$s $i $j") } }
    val h = { out@ for (i in 1..3) for (j in 1..3) { if (j == 2) continue@out; if (i == 2) break@out; println("h $i $j") } }
    h()
    // nested literals, and a loop over a sequence that is itself left
    val k = { val l = { all@ for (s in sequenceOf(1, 2)) { for (i in 1..3) { if (i == 2) break@all; println("k $s $i") } }; "l" }; all@ for (s in sequenceOf(1, 2)) { for (i in sequenceOf(1, 2)) { if (i == 2) break@all; println("K $s $i") } }; l() }
    println(k())
    println(last(listOf(1, 2, -3)))
}
