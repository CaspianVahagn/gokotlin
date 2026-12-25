// P-540 (PH-010, ADR-0066): a Go class goes where a Go interface is expected that it satisfies, although neither package names the other
import go.bytes.Buffer
import go.bytes.newBufferString
import go.compress.flate.Reader
import go.fmt.Stringer
import go.time.Duration
import go.time.Second

fun read(r: Reader) = println(r.readByte())
fun isNull(r: Reader?) = println(r == null)
fun show(s: Stringer?) = println(s?.string())
fun find(yes: Boolean): Buffer? = if (yes) newBufferString("x") else null

class Named(val n: Int) {
    override fun toString() = "named $n"
}

fun kind(b: Buffer?): String = when (b) {
    null -> "none"
    is Reader -> "a reader of ${b.len()}"
    else -> "no reader"
}

fun main() {
    read(newBufferString("abc"))
    read(newBufferString("xbc") as Reader)

    val b = newBufferString("12345")
    val r: Reader = b
    println(r.readByte())
    println(b.readByte())
    val more: List<Reader> = listOf(b, newBufferString("zz"))
    for (x in more) println(x.readByte())
    val f: (Reader) -> Unit = ::read
    f(b)

    // a nil pointer is null, not an interface that holds a nil pointer
    isNull(find(false))
    isNull(find(true))
    isNull(find(false) as Reader?)
    isNull(find(false) as? Reader)
    try {
        read(find(false) as Reader)
    } catch (e: NullPointerException) {
        println("null: ${e.message}")
    }

    // a defined integer with a value receiver
    show(Second)
    val none: Duration? = null
    show(none)

    println(b is Reader)
    println(kind(b) + ", " + kind(null))
    val any: Any = b
    if (any is Reader) println(any.readByte())
    // a class of the program is asked at run time
    println((Named(3) as Stringer).string())
}
