import go.bufio.newScanner
import go.errors.`is`
import go.fmt.errorf
import go.io.Closer
import go.io.Reader
import go.io.copy
import go.io.eof
import go.io.errUnexpectedEOF
import go.io.readAll
import go.os.errClosed
import go.strings.Builder
import go.strings.newReader

// P-329 (MK-18): a Kotlin class that implements io.Reader ends its stream by throwing the GoError of io.EOF; the Go method returns io.EOF itself
// (rt.TryImpl), so io.ReadAll, io.Copy and bufio.Scanner stop cleanly instead of failing with "EOF".
class StringReader(private val text: String, private val chunk: Int) : Reader, Closer {
    private val bytes = text.encodeToByteArray()
    private var at = 0
    var closed = false

    override fun read(p: ByteArray): Int {
        if (at == bytes.size) throw eof!!
        var n = 0
        while (n < p.size && n < chunk && at < bytes.size) {
            p[n] = bytes[at]
            n++
            at++
        }
        return n
    }

    // an error-only method (rt.TryImplErr): a second close throws os.ErrClosed, which Go gets as itself
    override fun close() {
        if (closed) throw errClosed!!
        closed = true
    }
}

// a reader that hands every call to a Go reader (goktmark's `readerOnly`): the io.EOF that the Go call throws goes back to Go as io.EOF
class ReaderOnly(private val r: Reader) : Reader {
    override fun read(p: ByteArray): Int = r.read(p)
}

// a reader that ends with an error wrapping io.ErrUnexpectedEOF (fmt.Errorf "%w", whose only result is an error: the stub call throws it): Go gets that error,
// not the GoError around it, and errors.Is still sees io.ErrUnexpectedEOF in it
class TruncatedReader : Reader {
    override fun read(p: ByteArray): Int {
        errorf("truncated after %d bytes: %w", 0, errUnexpectedEOF)
        return 0
    }
}

class Broken(message: String) : Exception(message)

// a Kotlin exception is the error as it is, thrown again in Kotlin as the same object
class BrokenReader(val failure: Broken) : Reader {
    override fun read(p: ByteArray): Int = throw failure
}

fun main() {
    val text = "first line\nsecond line\nthird"
    println(readAll(StringReader(text, 4)).decodeToString() == text)

    val sc = newScanner(StringReader(text, 5))
    val lines = mutableListOf<String>()
    while (sc.scan()) lines += sc.text()
    println(lines.joinToString("|") + " err=" + sc.err())

    val out = Builder()
    println(copy(out, StringReader("copied", 2)).toString() + " " + out.string())
    println(readAll(ReaderOnly(newReader(text))).size)

    // an empty reader: the first read already ends the stream
    println(readAll(StringReader("", 1)).size)

    try {
        readAll(TruncatedReader())
    } catch (e: GoError) {
        println("wrapped: " + e.message.startsWith("truncated after 0 bytes: ") + " is=" + `is`(e, errUnexpectedEOF) + " eof=" + (e == eof))
    }

    val boom = Broken("disk gone")
    try {
        readAll(BrokenReader(boom))
    } catch (e: Broken) {
        println("same=" + (e === boom) + " " + e.message)
    }

    // the Kotlin reader read through the Go interface: Go's io.EOF is thrown in Kotlin as a GoError equal to `eof`
    val r: Reader = StringReader("ab", 8)
    val buf = ByteArray(8)
    println(r.read(buf))
    try {
        r.read(buf)
    } catch (e: GoError) {
        println("end=" + (e == eof))
    }

    val c: Closer = StringReader("", 1)
    c.close()
    try {
        c.close()
    } catch (e: GoError) {
        println("closed: " + `is`(e, errClosed) + " " + e.message)
    }
}
