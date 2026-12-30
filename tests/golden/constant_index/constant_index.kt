// P-831: an index or bound that Go can compute, of a text that it can compute, fails when the program runs and not in the Go compiler
const val TEXT = "abc"
const val LETTER = 'q'
const val TWO = 2

fun attempt(name: String, f: () -> Any?) {
    try { println("$name ${f()}") } catch (e: IndexOutOfBoundsException) { println("$name out of bounds") } catch (e: IllegalArgumentException) { println("$name illegal") }
}

fun main() {
    attempt("plus") { ("" + 'b' + 0).substring(5) }
    attempt("fits") { ("" + 'b' + 0).substring(1) }
    attempt("template") { "a${1}b".substring(9) }
    attempt("names") { "a$TEXT$LETTER".substring(1, 9) }
    attempt("char plus") { ('x' + "yz").substring(4) }
    attempt("char text") { 'a'.toString().substring(3) }
    attempt("trimmed") { "  ab".trimIndent().substring(7) }
    attempt("get") { ("x" + LETTER)[2] }
    attempt("run time") { ("x" + TWO).substring(7) }
    attempt("max") { "abc".substring(maxOf(4, 2)) }
    attempt("min") { "abc".substring(minOf(-1, 2)) }
    attempt("order") { "abc".substring(maxOf(2, 1), 1) }
    attempt("list") { listOf(1, 2)[minOf(-1, 3)] }
    attempt("array") { intArrayOf(1, 2)[minOf(-1, 3)] }
    attempt("set") { val a = IntArray(3); a[minOf(-2, 0)] = 4; a.size }
    attempt("sub list") { listOf(1, 2).subList(maxOf(1, 0), 0) }
    println(intArrayOf(1, 2, 3)[maxOf(1, 2)])
    // the value of a block, whose statements stand before it in Go
    var x = 0
    attempt("block receiver") { run { x = 1; " x " }.substring(4) }
    attempt("block index") { "abc".substring(run { x += 1; 7 }) }
    attempt("block list index") { listOf(1, 2)[run { x += 1; -1 }] }
    attempt("block in a template") { "a${run { x += 1; 'b' }}".substring(5) }
    attempt("block order") { "abc".substring(run { x += 1; 2 }, run { x += 1; 1 }) }
    println(x)
}
