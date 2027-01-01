// P-871: a selector that never returns chooses none of the overloads; the message says what to write
fun main() {
    println(listOf(3, 1).sortedBy { TODO() })
}
