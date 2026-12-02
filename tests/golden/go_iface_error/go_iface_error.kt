import go.fmt.fprintfResult
import go.io.Closer
import go.io.Writer
import go.io.writeString

// An exception that a member throws is the error that the Go caller gets; nothing panics through Go
class Failing(private val limit: Int) : Writer, Closer {
    var written = 0

    override fun write(p: List<Byte>): Int {
        if (written + p.size > limit) throw IllegalStateException("disk full after $written")
        written += p.size
        return p.size
    }

    override fun close() {
        throw UnsupportedOperationException("not closable")
    }
}

fun main() {
    val w = Failing(10)
    println(writeString(w, "12345"))

    // Go returned the error of the member, as a Result: no exception, no panic
    val r = fprintfResult(w, "%s", "too long a text")
    println(r.isFailure)
    println(r.exceptionOrNull()?.message)

    // thrown again, as the exception it was
    try {
        writeString(w, "abcdefghijkl")
    } catch (e: IllegalStateException) {
        println("caught " + e.message)
    }
    println(w.written)

    // an error-only method: Unit, thrown
    val closer: Closer = w
    try {
        closer.close()
    } catch (e: UnsupportedOperationException) {
        println("caught " + e.message)
    }
}
