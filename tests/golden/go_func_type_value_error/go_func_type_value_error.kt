import go.archive.zip.Compressor
import go.archive.zip.FileHeader
import go.archive.zip.Writer as ZipWriter
import go.archive.zip.newWriter
import go.bytes.Buffer
import go.errors.`is`
import go.io.WriteCloser
import go.io.Writer
import go.io.errShortWrite
import go.io.fs.errPermission

// P-314: a Kotlin lambda as a named Go func type whose results are `(T, error)`: archive/zip.Compressor is `func(w io.Writer) (io.WriteCloser, error)`,
// the alias `(Writer) -> WriteCloser?`. The lambda returns the value (Go gets `(v, nil)`); an exception that it throws is the error that Go gets.

// a compressor that writes the text in upper case; zip closes it when the file is done
class Upper(private val out: Writer) : WriteCloser {
    var closed = false

    override fun write(p: ByteArray): Int {
        out.write(p.decodeToString().uppercase().encodeToByteArray())
        return p.size
    }

    override fun close() {
        closed = true
    }
}

fun makeUpper(out: Writer): WriteCloser? = Upper(out)

// one file with the method 99 that [register] registers; the text of the archive between the header and the directory, or what CreateHeader threw
fun archive(text: String, register: (ZipWriter) -> Unit): String {
    val buf = Buffer()
    val zw = newWriter(buf)
    register(zw)
    val fh = FileHeader()
    fh.name = "a.txt"
    fh.method = 99u
    val w = zw.createHeader(fh)
    w.write(text.encodeToByteArray())
    zw.close()
    val all = buf.string()
    return if (all.contains(text.uppercase())) "stored " + text.uppercase() else "missing"
}

// a trailing lambda that returns the value; zip closes the writer that it made
fun returning(): String {
    var made: Upper? = null
    val stored = archive("hello") { zw ->
        zw.registerCompressor(99u) { out ->
            val u = Upper(out)
            made = u
            u
        }
    }
    return stored + " closed=" + made!!.closed
}

// a thrown GoError is the error that CreateHeader returns: the caller catches it again, and `errors.Is` sees the Go error in it
fun throwingGoError(fail: Boolean): String {
    val denied = errPermission!!
    try {
        return archive("x") { zw ->
            zw.registerCompressor(99u) { out ->
                if (fail) throw denied
                Upper(out)
            }
        }
    } catch (e: GoError) {
        return "GoError equal=" + (e == denied) + " is=" + `is`(e, errPermission) + " " + e.message
    }
}

class NoCompressor(val method: Int) : Exception("no compressor for $method")

// a Kotlin exception goes through Go as the error and is thrown again as itself; the lambda's parameter named `err` keeps its name, the Go result is `err_1`
fun throwingKotlin(): String {
    val boom = NoCompressor(99)
    try {
        archive("x") { zw ->
            zw.registerCompressor(99u) { err ->
                if (boom.method == 99) throw boom
                Upper(err)
            }
        }
        return "stored"
    } catch (e: NoCompressor) {
        return "same=" + (e === boom) + " " + e.message
    }
}

// a lambda that only throws: Kotlin gives it the result type of the alias, so it is Go's func literal as well
fun onlyThrows(): String? {
    val failure = errShortWrite!!
    return try {
        archive("x") { zw -> zw.registerCompressor(99u) { _ -> throw failure } }
    } catch (e: GoError) {
        e.message
    }
}

// a function value of the alias, a function reference and a lambda with a `try`: the wrapper of P-65 around the Kotlin function
fun values(): List<String> {
    val comp: Compressor = { out -> Upper(out) }
    val viaTry: Compressor = { out ->
        try {
            Upper(out)
        } catch (e: IllegalStateException) {
            null
        }
    }
    return listOf(
        archive("value") { zw -> zw.registerCompressor(99u, comp) },
        archive("reference") { zw -> zw.registerCompressor(99u, ::makeUpper) },
        archive("trying") { zw -> zw.registerCompressor(99u, viaTry) },
        archive("inline") { zw ->
            zw.registerCompressor(99u, { out ->
                listOf(1, 2).forEach { if (it == 2) return@registerCompressor Upper(out) }
                null
            })
        },
    )
}

// Kotlin calls the alias value itself as a Kotlin function: it returns the value and throws
fun called(): String {
    val buf = Buffer()
    var calls = 0
    val comp: Compressor = { out -> if (calls++ == 0) Upper(out) else throw IllegalArgumentException("call $calls") }
    val w = comp(buf)!!
    w.write("abc".encodeToByteArray())
    val failed = try {
        comp(Buffer())
        "no"
    } catch (e: IllegalArgumentException) {
        e.message
    }
    return buf.string() + " " + failed
}

// the Result twin of the Go call holds the exception that the lambda threw
fun asResult(): String? {
    val zw = newWriter(Buffer())
    zw.registerCompressor(99u) { _ -> throw IllegalStateException("result") }
    val fh = FileHeader()
    fh.name = "r.txt"
    fh.method = 99u
    return zw.createHeaderResult(fh).exceptionOrNull()?.message
}

fun main() {
    println(returning())
    println(throwingGoError(false))
    println(throwingGoError(true))
    println(throwingKotlin())
    println(onlyThrows())
    println(values())
    println(called())
    println(asResult())
}
