import go.io.Closer
import go.io.ReadCloser
import go.io.Reader
import go.io.Writer
import go.io.closeResult
import go.io.nopCloser
import go.io.readResult
import go.io.writeResult
import go.net.Conn
import go.net.closeResult
import go.net.listen
import go.net.pipe
import go.net.setDeadlineResult
import go.strings.newReader
import go.time.now

// P-441 (MQ-011): the `Result` twins of the methods of Go interfaces, also of an inherited one (`net.Conn` closes as an `io.Closer`): the Go call itself, as for a struct
class Bad(val name: String) : Closer, Writer {
    override fun close() { throw IllegalStateException("$name: not now") }
    override fun write(p: ByteArray): Int = if (p.size > 2) throw IllegalArgumentException("$name: too long") else p.size
}

interface Named : Closer { val name: String }

class Good(override val name: String) : Named {
    var closed = 0
    override fun close() { closed++ }
}

fun Closer.closeQuietly() { closeResult() }

fun <T : Closer> closeAll(xs: List<T>): Int = xs.count { it.closeResult().isFailure }

fun drain(c: Conn): Int {
    try {
        return c.readResult(ByteArray(4)).getOrDefault(-1)
    } finally {
        c.closeResult()
    }
}

fun main() {
    val (a, b) = pipe()
    a!!.close()
    println(a.closeResult().isFailure)
    println(a.writeResult("x".toByteArray()).exceptionOrNull()?.message)
    println(b?.setDeadlineResult(now())?.isSuccess)
    println(drain(b!!))

    // a value of a subtype and of a second close
    val l = listen("tcp", "127.0.0.1:0")
    println(l.closeResult().isSuccess)
    println(l.closeResult().isFailure)
    l.closeQuietly()
    val rc: ReadCloser = nopCloser(newReader("abc"))!!
    println(rc.readResult(ByteArray(8)).getOrThrow())
    val r: Reader = rc
    println(r.readResult(ByteArray(8)).exceptionOrNull()?.message)

    // a Kotlin implementation: what it throws is the failure
    val bad = Bad("bad")
    println(bad.closeResult().exceptionOrNull())
    println(bad.writeResult("abc".toByteArray()).exceptionOrNull())
    println(bad.writeResult("ab".toByteArray()).getOrNull())
    val good = Good("good")
    val named: Named = good
    println(named.closeResult().isSuccess)
    println(closeAll(listOf(good, good)) + closeAll(listOf(bad)))
    println(good.closed)
}
