import go.fmt.fprintf
import go.io.Writer
import go.strings.*

// P-46 (Q164): a Kotlin interface that extends a Go interface; its implementers are Go values of it
interface Logger : Writer {
    fun name(): String
}

class Console(private val out: Builder) : Logger {
    override fun name() = "console"

    override fun write(p: List<Byte>): Int {
        out.writeString(name() + ": " + p.toByteArray().decodeToString())
        return p.size
    }
}

fun log(l: Logger, msg: String) {
    // a Logger is an io.Writer for Go
    fprintf(l, "%s\n", msg)
}

fun main() {
    val out = Builder()
    log(Console(out), "started")
    print(out.string())
}
