import go.fmt.fprintfResult
import go.io.Writer
import go.io.writeString

// A Go runtime error inside a member that Go calls (an index out of range) is the Kotlin exception of its kind in the error that Go gets (Q166)
class Broken : Writer {
    override fun write(p: List<Byte>): Int {
        return p[p.size].toInt()
    }
}

fun main() {
    val w = Broken()
    val r = fprintfResult(w, "%s", "abc")
    println(r.isFailure)
    println(r.exceptionOrNull() is IndexOutOfBoundsException)

    try {
        writeString(w, "xyz")
    } catch (e: IndexOutOfBoundsException) {
        println("caught index")
    }
}
