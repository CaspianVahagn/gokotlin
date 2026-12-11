import go.bytes.Buffer
import go.fmt.Stringer
import go.time.Millisecond
import go.time.Second
import go.time.unix

// P-240 (GK-091): `x.toString()` of a Go type with `String() string` is that method: a pointer receiver (`*bytes.Buffer`), a value receiver of a named
// non-struct type (`time.Duration`) and of a struct (`time.Time`), and a Go interface (`fmt.Stringer`)
class Name(val n: String) : Stringer {
    override fun string(): String = "name " + n
}

fun body(b: Buffer) = b.toString()

fun show(s: Stringer): String = s.toString()

fun main() {
    val b = Buffer()
    b.writeString("hello")
    println(b.toString())
    println(body(b).length)
    b.toString()
    val d = Second * 90
    println(d.toString())
    val half: String = (Millisecond * 1500).toString()
    println(half)
    println(unix(0, 0).utc().toString())
    println(show(Name("x")))
}
