// P-372: the helpers of a Go call used as a value (`rt.Must`, `rt.Check`, `rt.Must2`) are inlined: the success path is one compare, the throw is a call of
// a function that is not inlined (rt.throwGo). A Go error still becomes the exception of Kotlin (GoError, with the original as its cause).
import go.bytes.Buffer
import go.strconv.atoi

class Upper(val b: Buffer) {
    fun write(p: ByteArray): Int {
        b.write(p)
        return p.size
    }
}

fun parse(s: String): Int = atoi(s)

fun main() {
    val b = Buffer()
    val u = Upper(b)
    println(u.write("abc".toByteArray()))
    b.writeString("!")
    println(b.string())
    println(parse("42"))
    try {
        parse("x")
    } catch (e: Exception) {
        println("caught: ${e.message}")
    }
}
