// P-570: a Go interface as the bound of a type parameter is the Go constraint
import go.bytes.Buffer
import go.bytes.newBufferString
import go.fmt.Stringer
import go.io.Closer
import go.io.Reader
import go.io.Writer
import go.io.copy
import go.io.eof
import go.io.nopCloser
import go.io.readAll
import go.io.writeString
import go.time.March
import go.time.Month
import go.time.Second

fun <T : Reader> first(t: T): Int { val b = ByteArray(1); t.read(b); return b[0].toInt() }
fun <T : Stringer> text(t: T): String = "$t ${t.string()}"
class Holder<R : Reader>(val r: R) { fun all(): String = readAll(r).decodeToString(); fun raw(): R = r }
fun <T : Writer> T.put(s: String): T { write(s.encodeToByteArray()); return this }

// several bounds are one constraint
fun <T> echo(t: T, s: String): String where T : Reader, T : Writer { writeString(t, s); return readAll(t).decodeToString() }
fun <T> closing(t: T): String where T : Reader, T : Closer { try { return readAll(t).decodeToString() } finally { t.close() } }
interface Named { val name: String }
fun <T> mixed(t: T): String where T : Reader, T : Named = "${t.name} ${first(t)}"

// null
fun <T : Reader?> maybe(t: T): String = if (t == null) "none" else readAll(t).decodeToString()
fun <T : Reader?> safe(t: T): Int? = t?.read(ByteArray(2))
fun <T : Reader> opt(t: T?): String = if (t == null) "none" else "some ${first(t)}"

// a type parameter as the bound of another one
fun <R : Reader, T : R> sub(t: T): Int = t.read(ByteArray(2))
fun <R : Reader, T : R> keep(t: T, xs: MutableList<R>): R { xs.add(t); return t }

fun <T : Reader> kind(t: T): String = when (t) { is Buffer -> "buffer ${t.len()}"; else -> "other" }
fun <T : Stringer> count(xs: List<T>): Map<T, Int> { val m = mutableMapOf<T, Int>(); for (x in xs) m[x] = (m[x] ?: 0) + 1; return m }
fun <T : Stringer> longest(xs: List<T>): T = xs.maxBy { it.string().length }
interface Src<T : Reader> { fun src(): T; fun text(): String = readAll(src()).decodeToString() }
class BufferSrc(val s: String) : Src<Buffer> { override fun src(): Buffer = newBufferString(s) }
abstract class Pump<R : Reader, W : Writer>(val r: R, val w: W) { fun run(): Long = copy(w, r); abstract fun name(): String }
class BufferPump(r: Buffer, w: Buffer) : Pump<Buffer, Buffer>(r, w) { override fun name() = w.string() }
data class Labeled<T : Stringer>(val t: T, val n: Int)
inline fun <reified T : Reader> isA(x: Any): Boolean = x is T

// a Kotlin class that implements the Go interface
class Mine(val s: String) : Reader, Named {
    override val name = "mine"
    private var done = false
    override fun read(p: ByteArray): Int {
        if (done) throw eof!!
        done = true
        s.encodeToByteArray().copyInto(p)
        return s.length
    }
}

fun main() {
    println(first(newBufferString("a"))); println(text(Second)); println(text(March))
    println(Holder(newBufferString("hold")).all()); println(Holder(newBufferString("raw")).raw().string()); println(newBufferString("x").put("yz").string())
    println(echo(newBufferString("a"), "b")); println(closing(nopCloser(newBufferString("d"))!!))
    val nothing: Buffer? = null
    println(maybe(newBufferString("m"))); println(maybe(nothing)); println(safe(newBufferString("zz"))); println(safe(nothing))
    println(opt(newBufferString("o"))); println(opt<Buffer>(null))
    println(sub(newBufferString("abc"))); println(keep(newBufferString("s"), mutableListOf<Reader>()).read(ByteArray(9)))
    println(kind(newBufferString("abc"))); println(kind(Mine("x"))); println(isA<Buffer>(newBufferString("i")))
    println(count(listOf(March, Month(4), March))[March]); println(longest(listOf(Second, Second * 90)).string())
    println(BufferSrc("src").text())
    val pump = BufferPump(newBufferString("pump"), newBufferString(""))
    println(pump.run()); println(pump.name()); println(Labeled(March, 2) == Labeled(Month(3), 2)); println(Labeled(Second, 1).copy(n = 4))
    println(first(Mine("k"))); println(mixed(Mine("n"))); println(Holder(Mine("zz")).all()); println(first<Reader>(newBufferString("s")))
}
