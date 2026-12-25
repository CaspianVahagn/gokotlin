// P-584: a Kotlin class delegates a Go interface with `by`; Go code takes the class, and the Go method gives it every result of the delegate
import go.io.Reader
import go.io.Writer
import go.io.ReadWriter
import go.io.ReadCloser
import go.io.eof
import go.io.readAll
import go.fmt.fprintf
import go.strings.newReader
import go.strings.Builder
import go.bytes.Buffer

class Twice(val r: Reader) : Reader by r
class Named(w: Writer, val name: String) : Writer by w
class Rw(r: Reader, w: Writer) : Reader by r, Writer by w
class Both(val rw: ReadWriter) : ReadWriter by rw
class Expr(s: String) : Reader by newReader(s)
class Count(private val r: Reader) : Reader by r {
    var calls = 0
    override fun read(p: ByteArray): Int { calls++
        return r.read(p) }
}
class Cl(val rc: ReadCloser) : ReadCloser by rc { override fun close() { println("closed")
    rc.close() } }
open class Op(val r: Reader) : Reader by r
class OpSub(r: Reader) : Op(r) { override fun read(p: ByteArray): Int { println("sub")
    return super.read(p) } }
object Ob : Reader by newReader("object")

fun text(r: Reader): String = readAll(r).decodeToString()
fun main() {
    println(text(Twice(newReader("abc")))); val b = Builder(); fprintf(Named(b, "n"), "%d-%s", 4, "x"); println(b.string())
    val rw = Rw(newReader("in"), b); fprintf(rw, "|"); println(text(rw) + b.string())
    val buf = Buffer(); val bo = Both(buf); fprintf(bo, "both"); println(text(bo)); println(text(Expr("expr")))
    val c = Count(newReader("count")); println(text(c) + c.calls); println(text(Op(newReader("open")))); println(text(OpSub(newReader("opsub")))); println(text(Ob))
    val p = ByteArray(2); val t = Twice(newReader("xyz")); println(t.read(p)); println(t.read(p)); try { t.read(p) } catch (e: GoError) { println(e == eof) }
    val asR: Reader = t; try { println(asR.read(p)) } catch (e: GoError) { println("eof " + (e == eof)) }
}
