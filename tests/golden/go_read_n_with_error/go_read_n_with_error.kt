import go.bufio
import go.bytes.Buffer
import go.compress.gzip
import go.io.Reader
import go.io.eof
import go.io.errClosedPipe
import go.io.errUnexpectedEOF
import go.io.multiReader
import go.io.readFull
import go.io.readResult
import go.strings
import go.testing.iotest

// P-341 (Q798): a Go read may hand over its last bytes together with io.EOF (`(11, EOF)`); Kotlin gets the bytes, and the next call throws the EOF
// (rt.EOFLater). Read / ReadAt of any receiver, ReadString / ReadBytes / ReadSlice; the throwing form, the `fResult` twin and a `try` compiled as an error check.

fun compressed(text: String): ByteArray {
    val buf = Buffer()
    val zw = gzip.newWriter(buf)
    zw.write(text.encodeToByteArray())
    zw.close()
    return buf.bytes()
}

// the usual Kotlin loop: read until the GoError of io.EOF ends it
fun readChunks(r: Reader, size: Int): String {
    val out = StringBuilder()
    val buf = ByteArray(size)
    try {
        while (true) {
            val n = r.read(buf)
            out.append(buf.decodeToString(0, n))
        }
    } catch (e: GoError) {
        if (e != eof) throw e
    }
    return out.toString()
}

// a `try` around the single call: an error check in Go (`n, err := rt.EOFLater(r.Read(...))`)
fun readChecked(r: Reader): String {
    val out = StringBuilder()
    val buf = ByteArray(64)
    while (true) {
        var n = 0
        try {
            n = r.read(buf)
        } catch (e: GoError) {
            out.append("|end")
            break
        }
        out.append(buf.decodeToString(0, n))
    }
    return out.toString()
}

// the `fResult` twin of the Go interface (an inline extension over the throwing form)
fun readResults(r: Reader): String {
    val out = StringBuilder()
    val buf = ByteArray(64)
    while (true) {
        val n = r.readResult(buf).getOrNull() ?: break
        out.append(buf.decodeToString(0, n))
    }
    return out.toString()
}

fun main() {
    val text = "hello gzip"
    // gzip.Reader returns (10, EOF) from its first Read: the struct method, the Go interface, the struct's own `fResult` twin
    val zr = gzip.newReader(bytes(compressed(text)))
    val buf = ByteArray(64)
    val n = zr.read(buf)
    println("first read: $n " + buf.decodeToString(0, n))
    try {
        zr.read(buf)
    } catch (e: GoError) {
        println("then: " + (e == eof))
    }
    println("loop: " + readChunks(gzip.newReader(bytes(compressed(text))), 64))
    println("small buffer: " + readChunks(gzip.newReader(bytes(compressed(text))), 3))
    println("checked: " + readChecked(gzip.newReader(bytes(compressed(text)))))
    println("results: " + readResults(gzip.newReader(bytes(compressed(text)))))
    val zr2 = gzip.newReader(bytes(compressed(text)))
    val first = zr2.readResult(buf)
    println("twin: " + first.getOrNull() + " then " + zr2.readResult(buf).isFailure)

    // iotest.DataErrReader hands the final error (io.EOF) over with the final data
    println("data err: " + readChunks(iotest.dataErrReader(strings.newReader("hello"))!!, 2) + " / " + readChunks(iotest.dataErrReader(strings.newReader("hello"))!!, 64))
    // the value of a read that nobody reads: the bytes are in the buffer, the EOF comes with the next call
    val d = iotest.dataErrReader(strings.newReader("abc"))!!
    d.read(buf)
    println("statement: " + buf.decodeToString(0, 3))
    // both results dropped: the Go call alone (`_, _ = d.Read(...)`), the `fResult` twin and a `try` that ignores every error
    val dropped = iotest.dataErrReader(strings.newReader("xyz"))!!
    val zr3 = gzip.newReader(bytes(compressed("dropped")))
    zr3.readResult(buf)
    try {
        dropped.read(buf)
    } catch (_: Throwable) {
    }
    println("dropped: " + buf.decodeToString(0, 7))

    // ReadString / ReadBytes / ReadSlice: the last line without its delimiter
    val lines = mutableListOf<String>()
    val br = bufio.newReader(strings.newReader("one\ntwo\nthree"))
    try {
        while (true) lines += br.readString('\n'.code.toUByte())
    } catch (e: GoError) {
        lines += "<" + e.message + ">"
    }
    println(lines.joinToString("|").replace("\n", "\\n"))
    val bb = bufio.newReader(strings.newReader("x;y"))
    println(bb.readBytes(';'.code.toUByte()).decodeToString() + bb.readBytes(';'.code.toUByte()).decodeToString() + " " + bb.readBytesResult(';'.code.toUByte()).isFailure)
    val bs = bufio.newReader(strings.newReader("tail"))
    println(bs.readSlice('\n'.code.toUByte()).decodeToString())
    val sb = Buffer()
    sb.writeString("buffered")
    println(sb.readString('\n'.code.toUByte()))

    // ReadAt at the end of the input: the 2 bytes that were there, the next offset throws
    val sr = strings.newReader("hello")
    val at = ByteArray(8)
    println("readAt: " + sr.readAt(at, 3L) + " " + at.decodeToString(0, 2))
    try {
        sr.readAt(at, 5L)
    } catch (e: GoError) {
        println("readAt end: " + (e == eof))
    }

    // unchanged: an error other than io.EOF is thrown, even with data (the 3 bytes of this call are lost)
    val failing = iotest.dataErrReader(multiReader(strings.newReader("abc"), iotest.errReader(errClosedPipe)))!!
    try {
        failing.read(buf)
    } catch (e: GoError) {
        println("other error: " + e.message)
    }
    // unchanged: ReadFull (a package function) reports a short read by its error, Peek by io.EOF
    try {
        readFull(strings.newReader("ab"), ByteArray(4))
    } catch (e: GoError) {
        println("readFull: " + (e == errUnexpectedEOF))
    }
    try {
        bufio.newReader(strings.newReader("ab")).peek(4)
    } catch (e: GoError) {
        println("peek: " + (e == eof))
    }
}

fun bytes(b: ByteArray): Reader = go.bytes.newReader(b)
