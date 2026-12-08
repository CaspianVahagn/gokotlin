// P-138 (Q215): a local whose only read is in a statement that the generated Go drops (`if (!first) s += ""` does nothing) is still declared and used:
// Go rejects "declared and not used" where Kotlin only warns.
fun main() {
    var s = ""
    var first = true
    for (w in listOf("a", "b", "c")) {
        if (!first) s += ""
        s += w
        first = false
    }
    println(s)
}
