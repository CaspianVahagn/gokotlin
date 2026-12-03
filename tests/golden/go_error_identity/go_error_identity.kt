import go.io.*

fun main() {
    // P-19 (Q162): a Go error variable read twice is the same error: `==` holds (it compared two fresh wrappers before)
    val a = eof
    val b = eof
    println(a == b)
    println(a == eof)
    println(a != errUnexpectedEOF)
    println(a?.message)
}
