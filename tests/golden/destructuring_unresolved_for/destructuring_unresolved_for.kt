// P-193 (Q539): a destructuring `for` loop over an unresolved call. Reported: the unresolved `pairs`; the `component1()` / `component2()` errors of
// the loop variables and the call `show()` of a variable are its consequences. After the loop `show` is a real unresolved reference again.
fun main() {
    val words = listOf("a", "b")
    for ((i, show) in words.pairs()) {
        println(i)
        show()
    }
    show()
}
