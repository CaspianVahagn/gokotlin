import go.bytes.Buffer
import go.bytes.newBufferString
import go.fmt.Stringer
import go.net.url.parse
import go.sync.Mutex

// P-693: the text of a Go value is what its `String()` reads at that time, and a class whose text is the `string()` of a Go interface may write in it
class Loud(val log: MutableList<String>) : Stringer {
    override fun string(): String {
        log.add("text")
        return "L${log.size}"
    }
}

/** A lock is no write that anybody sees. */
class Guarded(var n: Int) {
    private val lock = Mutex()
    override fun toString(): String {
        lock.lock()
        val text = "G$n"
        lock.unlock()
        return text
    }
}

/** Reads the buffer and empties it. */
class Drained(val buf: Buffer) {
    override fun toString(): String {
        val text = buf.string()
        buf.reset()
        return text
    }
}

fun main() {
    val buf = newBufferString("a")
    println("$buf ${if (buf.writeString("b") > 0) 1 else 2} $buf")
    val u = parse("http://a/b")
    println("$u ${run { u.host = "z"; 1 }} $u")
    val log = mutableListOf<String>()
    val s: Stringer = Loud(log)
    println("$s ${if (log.size > 0) "after" else "before"}")
    val g = Guarded(1)
    println("$g ${if (log.size > 1) "after" else "before"}")
    val d = Drained(buf)
    println("$d ${if (buf.len() == 0) "after" else "before"}")
}
