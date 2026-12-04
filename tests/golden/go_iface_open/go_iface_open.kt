import go.fmt.fprintf
import go.fmt.fprintln
import go.io.Writer
import go.strings.*

// P-46 (Q164): an open class implements the Go interface io.Writer; Go calls its Write, and an override in a subclass is the one that runs
open class Sink(protected val out: Builder) : Writer {
    var calls = 0

    override fun write(p: List<Byte>): Int {
        calls++
        out.writeString(p.toByteArray().decodeToString())
        return p.size
    }
}

class Upper(out: Builder) : Sink(out) {
    override fun write(p: List<Byte>): Int {
        out.writeString("[upper] ")
        return super.write(p.toByteArray().decodeToString().uppercase().encodeToByteArray().asList())
    }
}

fun main() {
    val plain = Builder()
    val a = Sink(plain)
    fprintf(a, "hello %s\n", "world")
    print(plain.string())

    val loud = Builder()
    val b = Upper(loud)
    fprintf(b, "hello %s\n", "world")
    fprintln(b, "second", "line")
    print(loud.string())
    println(b.calls)

    // through a variable of the base type: the override still runs
    val c: Sink = Upper(loud)
    fprintf(c, "again\n")
    print(loud.string())
}
