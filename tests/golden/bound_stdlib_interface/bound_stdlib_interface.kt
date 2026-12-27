// P-720: a type parameter bounded by a stdlib interface that a program can implement has the `rt` interface as its Go constraint
class R : AutoCloseable { override fun close() { println("closed R") } }
class It(var i: Int = 0) : Iterator<Int> { override fun next() = i++; override fun hasNext() = i < 3 }
class Rev : Comparator<Int> { override fun compare(a: Int, b: Int) = b - a }
class Nums : Iterable<Int> { override fun iterator(): Iterator<Int> = It() }
interface Named { val name: String }
class Both(override val name: String) : AutoCloseable, Named { override fun close() { println("closed $name") } }
interface G : AutoCloseable
class H : G { override fun close() { println("closed H") } }
@JvmInline value class V(val s: String) : AutoCloseable { override fun close() { println("closed $s") } }

fun <T : AutoCloseable> a(t: T): T { t.close(); return t }

fun <T : Iterator<Int>> i(t: T) = t.next()
fun <T : Comparator<Int>> k(t: T) = t.compare(1, 2)
class Box<T : AutoCloseable>(val t: T) { fun end() = t.close() }
fun <T : AutoCloseable> g(t: T) { t.use { println("in") } }
fun <T> w(t: T) where T : AutoCloseable, T : Named { t.use { println("using ${it.name}") } }
fun <T : AutoCloseable?> n(t: T) { t?.close(); t.use { println("nullable $t".substring(0, 8)) } }
fun <T : AutoCloseable> T.ext(): T { close(); return this }
fun <T : AutoCloseable> outer(t: T) = a(t)
fun <T : Iterator<Int>> drain(t: T): Int { var s = 0; for (x in t) s += x; return s }
fun <T : Iterable<Int>> total(t: T): Int { var s = 0; for (x in t) s += x; return s }
fun <T : Iterable<Int>> counted(t: T) = t.count() + t.iterator().next()
fun <T : Iterable<Int>> passes(t: T) = total(t)
fun <T : Iterable<Int>> same(t: T): T = t
fun <E, T : Iterator<E>> first(t: T): E = t.next()
fun <T : Comparator<Int>> sorted(t: T) = listOf(2, 1, 3).sortedWith(t)
fun <T : Comparator<T>> self(t: T) = t.compare(t, t)
fun closer(t: AutoCloseable) = t.close()
fun <T : AutoCloseable> give(t: T) = closer(t)

interface Sh { fun area(): Int }
fun <T : Sh?> shape(t: T): String = "${t?.area()}"
fun main() {
    println(shape(null))
    a(R()); println(i(It())); println(k(Rev())); println(k(compareBy { it })); println(k(naturalOrder()))
    Box(R()).end(); g(R()); w(Both("b")); n(R()); n(null); R().ext(); outer(R()); a(H()); a(V("v"))
    a(object : AutoCloseable { override fun close() { println("closed anon") } })
    g(object : AutoCloseable { override fun close() { println("closed anon2") } })
    val c: AutoCloseable = R(); a(c).close(); give(R())
    println(drain(It())); println(drain(listOf(4, 5).iterator())); println(i(listOf(9).iterator())); println(total(Nums())); println(counted(Nums())); println(passes(Nums()))
    val it: Iterable<Int> = listOf(1, 2); println(total(it)); println(same(listOf(1, 2)))
    println(first<String, Iterator<String>>(listOf("s").iterator())); println(first(listOf("s").iterator())); println(sorted(Rev()))
    val cs: Box<AutoCloseable> = Box(R()); cs.end()
}
