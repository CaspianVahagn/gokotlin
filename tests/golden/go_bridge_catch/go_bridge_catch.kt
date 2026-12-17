// P-373: the Go method of a Kotlin member that implements a Go interface method is `defer rt.CatchGo(&err)` and named results: no closure, no generic frame
// (`rt.TryImpl` was both). An exception that the member throws is the error that Go gets, a GoError the Go error it wraps (`io.EOF` is Go's sentinel), a result that the
// member did not return is the zero value, and a panic that is no Throwable goes on. A parameter named `err` does not clash with the named error result.
import go.io.Closer
import go.io.eof
import go.io.Reader as GoReader
import go.io.RuneReader
import go.io.Writer
import go.io.readAll
import go.strings.Builder
import go.strings.newReader

class Sink(private val out: Builder, private val limit: Int) : Writer {
    override fun write(err: ByteArray): Int {
        if (out.len() + err.size > limit) throw IllegalStateException("sink full")
        out.writeString(err.decodeToString())
        return err.size
    }
}

class Stream(private val text: String) : GoReader {
    private var pos = 0
    override fun read(p: ByteArray): Int {
        if (pos >= text.length) throw eof!!
        p[0] = text[pos].code.toByte()
        pos++
        return 1
    }
}

class Gate(private val fail: Boolean) : Closer {
    var closed = 0
    override fun close() {
        closed++
        if (fail) throw IllegalStateException("close failed")
    }
}

class Digits(private val text: String) : RuneReader {
    private var pos = 0
    override fun readRune(): Pair<Char, Int> {
        if (pos >= text.length) throw eof!!
        return Pair(text[pos++], 1)
    }
}

fun main() {
    val out = Builder()
    val sink = Sink(out, 6)
    println(sink.write("abc".encodeToByteArray()))
    val w: Writer = sink
    println(w.write("def".encodeToByteArray()))
    try {
        w.write("g".encodeToByteArray())
    } catch (e: Exception) {
        println("write: ${e.message}")
    }
    println(out.string())

    println(String(readAll(Stream("hello"))))

    val ok = Gate(false)
    val bad = Gate(true)
    val c: Closer = bad
    ok.close()
    try {
        c.close()
    } catch (e: Exception) {
        println("close: ${e.message}")
    }
    println("${ok.closed} ${bad.closed}")

    val r: RuneReader = Digits("42")
    println(r.readRune())
    println(r.readRune())
    try {
        r.readRune()
    } catch (e: Exception) {
        println("rune: ${e.message}")
    }
}
