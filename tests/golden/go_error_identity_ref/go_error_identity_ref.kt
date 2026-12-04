import go.io.*

fun main() {
    // P-47 (Q162, closed by design): a Go error value is wrapped on every read, so reference identity is not a property of it; `===` on it is reported and `==` compares the errors (go_error_identity)
    println(eof == eof)
    println(eof === eof)
}
