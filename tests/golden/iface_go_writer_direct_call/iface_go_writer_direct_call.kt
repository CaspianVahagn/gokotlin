import go.bytes.Buffer
import go.fmt.fprintf
import go.io.Writer
import go.os.errClosed
import go.strings.Builder

// P-345 (MK-34): a Kotlin call of `write` through a Kotlin interface that extends io.Writer is the call of the implementer's Kotlin twin `Write_`:
// no rt.Must at the call, no rt.TryImpl in between. Go callers (fprintf) still go through the Go method `Write`.
interface BufWriter : Writer {
    fun flush()
}

// no members of its own: still no Go writer is one (the twin keeps them out)
interface PlainWriter : Writer

// two levels deep: the twin comes with BufWriter
interface Deep : BufWriter

class Broken(message: String) : Exception(message)

class Buf(private val out: Builder) : Deep {
    var n = 0
    var failure: Broken? = null
    var closed = false

    override fun write(p: ByteArray): Int {
        failure?.let { throw it }
        if (closed) throw errClosed!!
        out.writeString(p.decodeToString())
        n += p.size
        return p.size
    }

    override fun flush() {
        println("flush " + n)
    }
}

// an open class and a subclass that overrides write and calls super.write
open class Counting(protected val out: Builder) : BufWriter {
    var bytes = 0

    override fun write(p: ByteArray): Int {
        bytes += p.size
        out.writeString(p.decodeToString())
        return p.size
    }

    override fun flush() {
        println("counted " + bytes)
    }
}

class Loud(out: Builder) : Counting(out) {
    override fun write(p: ByteArray): Int = super.write(p.decodeToString().uppercase().encodeToByteArray())
}

// a Go writer reaches a BufWriter through a Kotlin adapter: its write is the Go call (bridged in that direction only)
class GoAdapter(private val w: Writer) : BufWriter {
    override fun write(p: ByteArray): Int = w.write(p)

    override fun flush() {}
}

// an interface that declares the Go member again: its Go interface has the twin itself
interface Explicit : Writer {
    override fun write(p: ByteArray): Int
}

// a user member called like the twin is renamed (Write_2), the twin keeps its name
class Clash(private val out: Builder) : Explicit {
    override fun write(p: ByteArray): Int {
        out.writeString("<" + p.decodeToString() + ">")
        return p.size
    }

    fun Write_(): String = "user Write_"
}

fun emitExplicit(e: Explicit, s: String): Int = e.write(s.encodeToByteArray())

fun emit(w: BufWriter, s: String): Int = w.write(s.encodeToByteArray())

fun emitDeep(d: Deep, s: String): Int = d.write(s.encodeToByteArray())

fun <T : BufWriter> emitGeneric(t: T, s: String): Int = t.write(s.encodeToByteArray())

fun emitNullable(w: BufWriter?, s: String): Int? = w?.write(s.encodeToByteArray())

// a smart cast from the Go interface to the Kotlin one
fun emitSmart(w: Writer, s: String): Int = if (w is BufWriter) w.write(s.encodeToByteArray()) else -1

// the Go interface itself: a Go value may be behind it, so the call stays the Go call
fun emitGo(w: Writer, s: String): Int = w.write(s.encodeToByteArray())

fun main() {
    val out = Builder()
    val buf = Buf(out)
    println(emit(buf, "a"))
    println(emitDeep(buf, "bc"))
    println(emitGeneric(buf, "def"))
    println(emitNullable(buf, "g"))
    println(emitNullable(null, "never"))
    println(buf.write("h".encodeToByteArray()))
    println(emitGo(buf, "i"))
    println(emitSmart(buf, "s"))
    fprintf(buf, "%d!", 42)
    buf.flush()
    println(out.string())

    // function references: bound through the interface, unbound of the interface and of the class
    val bound = (buf as BufWriter)::write
    val unbound = BufWriter::write
    val ofClass = Buf::write
    println(bound("j".encodeToByteArray()) + unbound(buf, "k".encodeToByteArray()) + ofClass(buf, "l".encodeToByteArray()))

    val c = Builder()
    val loud = Loud(c)
    emit(loud, "quiet ")
    emitGeneric(loud, "words")
    fprintf(loud, " via %s", "go")
    loud.flush()
    println(c.string())

    val x = Builder()
    val clash = Clash(x)
    emitExplicit(clash, "explicit")
    fprintf(clash, "%s", "go")
    println(x.string() + " " + clash.Write_())

    // an anonymous object
    val counted = Builder()
    val anon = object : BufWriter {
        override fun write(p: ByteArray): Int {
            counted.writeString(p.decodeToString().reversed())
            return p.size
        }

        override fun flush() {
            println("anon " + counted.string())
        }
    }
    emit(anon, "olleh")
    emitGeneric(anon, " dlrow")
    anon.flush()

    // a Go writer (bytes.Buffer) through the adapter
    val gb = Buffer()
    val adapter = GoAdapter(gb)
    emit(adapter, "go ")
    emitGeneric(adapter, "buffer")
    println(gb.string())
    println(emitSmart(gb, "never"))

    // a Go value is no BufWriter (it has no twin)
    val any: Any = gb
    println(any is BufWriter)
    println(any is PlainWriter)
    println((adapter as Any) is BufWriter)

    // an exception of the implementer reaches the Kotlin caller of the twin as the same object
    val thrown = Broken("broken write")
    buf.failure = thrown
    try {
        emit(buf, "x")
    } catch (e: Broken) {
        println("same: " + (e === thrown) + " " + e.message)
    }
    // and reaches a Go caller as the error of Write; fprintf throws it again in Kotlin
    try {
        emitGeneric(buf, "x")
    } catch (e: Broken) {
        println("generic same: " + (e === thrown))
    }
    try {
        fprintf(buf, "x")
    } catch (e: Broken) {
        println("through Go same: " + (e === thrown))
    }
    buf.failure = null

    // a thrown GoError: the Kotlin caller of the twin gets it as it was thrown, a Go caller gets os.ErrClosed itself
    buf.closed = true
    try {
        emit(buf, "x")
    } catch (e: GoError) {
        println("twin: " + (e == errClosed!!) + " " + e.message)
    }
    try {
        fprintf(buf, "x")
    } catch (e: GoError) {
        println("through Go: " + (e == errClosed!!) + " " + e.message)
    }
}
