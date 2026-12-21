import go.bytes.Buffer
import go.time.Second
import go.time.unix

// P-433 (Q598, EV-012): a Go value with `String() string` in a string template prints its String(), as `x.toString()` does (P-240): a pointer receiver
// (`*bytes.Buffer`), a named number type with a value receiver (`time.Duration`) and a struct with one (`time.Time`).
fun main() {
    val b = Buffer()
    b.writeString("hello")
    println("buf=$b")
    val d = Second * 90
    println("dur=$d")
    val t = unix(0, 0).utc()
    println("at $t")
    val both = "$d and $t"
    println(both)
    println("len=${b.toString().length} ${b}")
}
