// P-584: delegation of Go interfaces with several, nullable and error results, to Kotlin classes and Kotlin interfaces that extend them, with overrides beside it
import go.io.Reader
import go.io.RuneScanner
import go.io.StringWriter
import go.io.Writer
import go.io.WriterTo
import go.io.copy
import go.io.eof
import go.io.readAll
import go.fmt.Stringer
import go.fmt.fprint
import go.fmt.sprint
import go.fmt.fscan
import go.net.Addr
import go.net.Conn
import go.net.Listener
import go.net.listen
import go.net.dial
import go.net.http.Client
import go.net.http.Request
import go.net.http.Response
import go.net.http.RoundTripper
import go.net.http.newRequest
import go.sort.Interface
import go.sort.sort
import go.strings.Builder
import go.strings.newReader
import go.testing.iotest.dataErrReader
import go.context.Context
import go.context.background
import go.context.withValue
import go.time.Time

class Twice(r: Reader) : Reader by r
interface Logger : Writer { fun name(): String }
class Console(private val out: Builder) : Logger {
    override fun name() = "console"
    override fun write(p: ByteArray): Int { out.writeString(name() + ":" + p.decodeToString())
        return p.size }
}
class Named(private val l: Logger) : Logger by l { override fun name() = "named" }
class OverK(c: Console) : Writer by c
class Runes(s: String) : RuneScanner by newReader(s)
class Str(val a: Stringer) : Stringer by a
class S1(val n: Int) : Stringer { override fun string(): String = "s$n" }
class Ints(val xs: MutableList<Int>) : Interface {
    override fun len(): Int = xs.size
    override fun less(i: Int, j: Int): Boolean = xs[i] < xs[j]
    override fun swap(i: Int, j: Int) { val t = xs[i]
        xs[i] = xs[j]
        xs[j] = t }
}
class Rev(private val x: Interface) : Interface by x { override fun less(i: Int, j: Int): Boolean = x.less(j, i) }
class Trip(val t: RoundTripper) : RoundTripper by t
class Null : RoundTripper { override fun roundTrip(p0: Request): Response? = null }
class Tagged(val c: Conn, val tag: String) : Conn by c { override fun write(p: ByteArray): Int = c.write((tag + p.decodeToString()).encodeToByteArray()) - tag.length }
class Ln(val l: Listener) : Listener by l { override fun accept(): Conn = Tagged(l.accept(), "<") }
class Ctx(val c: Context) : Context by c { override fun value(key: Any?): Any? = if (key == "mine") "yes" else c.value(key) }
class Wt(w: WriterTo) : WriterTo by w
class Var(var r: Reader) : Reader by r
enum class En(val w: StringWriter) { X(Builder()) }
open class Base(val z: Int)
class Ext(r: Reader, z: Int) : Base(z), Reader by r
class ErrW : Writer { override fun write(p: ByteArray): Int = throw IllegalStateException("full") }
class ByErr(w: Writer) : Writer by w
data class Dc(val r: Reader, val n: Int) : Reader by r

fun main() {
    println(readAll(Twice(dataErrReader(newReader("tail"))!!)).decodeToString())
    val b = Builder(); fprint(Named(Console(b)), "a"); fprint(OverK(Console(b)), "b"); println(b.string())
    val l: Logger = Named(Console(b)); println(l.name() + l.write("zz".encodeToByteArray()))
    val rs = Runes("héy"); println(rs.readRune()); println(rs.readRune()); rs.unreadRune(); println(rs.readRune())
    println(sprint(Str(S1(4)))); println(Str(S1(5)).string())
    val xs = mutableListOf(3, 1, 2); sort(Rev(Ints(xs))); println(xs)
    val client = Client(); client.transport = Trip(Null())
    try { client.`do`(newRequest("GET", "http://example.invalid/", null)) } catch (e: GoError) { println(e.message) }
    val ln = Ln(listen("tcp", "127.0.0.1:0")); val a: Addr = ln.addr(); println(a.network())
    val cl = dial("tcp", a.toString()); val sv = ln.accept(); sv.write("hey".encodeToByteArray()); sv.close(); println(readAll(cl).decodeToString()); ln.close()
    val c = Ctx(withValue(background(), "k", 7)); println(c.value("mine")); println(c.value("k")); println(withValue(c, "z", 1).value("k")); println(c.err() == null)
    val o = Builder(); println(Wt(newReader("wt")).writeTo(o)); println(o.string())
    val v = Var(newReader("one")); v.r = newReader("two"); println(readAll(v).decodeToString())
    val e = Ext(newReader("ext"), 3); println(readAll(e).decodeToString() + e.z)
    try { fprint(ByErr(ErrW()), "x") } catch (x: Exception) { println(x.message) }
    val d = Dc(newReader("data"), 1); println(readAll(d.copy(n = 2)).decodeToString())
    val an = object : Reader by newReader("anon") { val k = 1 }; println(readAll(an).decodeToString() + an.k)
}
