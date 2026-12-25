// the code under test (P-494): a gate that is null; main prints, so the case is a program too
fun gate(): Chan<Unit>? = null

fun open(): Chan<Unit>? = Chan<Unit>(1)

fun main() {
    val closed = gate()
    println("gate: $closed")
    println(closed)
    println(open() != null)
}
