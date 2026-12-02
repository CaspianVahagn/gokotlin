import go.fmt.fprintf
import go.fmt.fprintln
import go.io.Writer
import go.strings.*

// A Kotlin class that implements the Go interface io.Writer: Go calls its Write
class Upper(private val out: Builder) : Writer {
    var calls = 0

    override fun write(p: List<Byte>): Int {
        calls++
        out.writeString(p.toByteArray().decodeToString().uppercase())
        return p.size
    }
}

fun main() {
    val out = Builder()
    val w = Upper(out)
    fprintf(w, "hello %s, %d\n", "world", 42)
    fprintln(w, "second", "line")
    print(out.string())
    println(w.calls > 0)

    // the Kotlin member is still a Kotlin member
    println(w.write("abc".encodeToByteArray().asList()))
    println(out.len())
}
