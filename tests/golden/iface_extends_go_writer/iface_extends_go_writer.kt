import go.io.Writer
import go.strings.Builder

// P-334 (MK-08): `write` of a Kotlin interface that extends io.Writer compiles; since P-345 it is the implementer's Kotlin twin `Write_`, not the Go method `Write`
interface BufWriter : Writer {
    fun flush()
}

// two levels deep
interface Deep : BufWriter

class Buf(private val out: Builder) : Deep {
    var n = 0

    override fun write(p: ByteArray): Int {
        if (p.isEmpty()) throw IllegalStateException("empty write")
        out.writeString(p.decodeToString())
        n += p.size
        return p.size
    }

    override fun flush() {
        println("flush " + n)
    }
}

fun emit(w: BufWriter, s: String) {
    val k = w.write(s.encodeToByteArray())
    println(k)
    w.flush()
}

fun emitDeep(d: Deep) {
    d.write("deep".encodeToByteArray())
}

fun main() {
    val b = Builder()
    val buf = Buf(b)
    emit(buf, "hello ")
    emitDeep(buf)
    buf.write("!".encodeToByteArray())
    println(b.string())
    // an exception of the Kotlin body comes back through the Go method
    try {
        emit(buf, "")
    } catch (e: IllegalStateException) {
        println("caught: " + e.message)
    }
}
