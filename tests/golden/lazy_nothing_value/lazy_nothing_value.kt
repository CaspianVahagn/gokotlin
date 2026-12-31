// P-859: a `lazy` whose lambda never completes, a nullable value, and a `Lazy` made in inline functions
interface Shape { fun area(): Int }
class Sq(val side: Int) : Shape { override fun area() = side * side }
fun boom(): Nothing = throw IllegalStateException("boom")
class P { val a: Int by lazy { boom() }; val b: String? by lazy { error("b") }; private val c: Shape by lazy { throw IllegalStateException("c") }; fun c() = c; val u by lazy { println("unit") } }
val top: Int by lazy { boom() }
val lt: Lazy<Int> = lazy { boom() }
fun t(f: () -> Any?) = try { println(f()) } catch (e: IllegalStateException) { println("caught ${e.message}") }
inline fun <T> once(crossinline f: () -> T): Lazy<T> = lazy { f() }
inline fun <T> twice(noinline f: () -> T): Pair<Lazy<T>, Lazy<T>> = Pair(lazy(f), lazy(f))
fun use(vararg l: Lazy<Shape>) = l.sumOf { it.value.area() }
fun main() {
    val p = P(); t { p.a }; t { p.a }; t { p.b }; t { p.c() }; p.u; p.u; t { top }; t { lt.value }
    val o: Lazy<Shape> = once { Sq(2) }; println(o.value.area())
    val q: Lazy<Shape> = once { if (p.hashCode() == 0) boom() else Sq(3) }; println(q.value.area())
    val s = lazy { Sq(4) }; println(use(s, lazy { Sq(1) }))
    val tw = twice { Sq(5) }; val w: Lazy<Shape> = tw.first; println(w.value.area())
    val r: Lazy<Shape> = lazy { if (s.value.side > 3) return@lazy Sq(6); object : Shape { override fun area() = 0 } }; println(r.value.area())
    val n: Lazy<Shape?> = lazy { if (s.value.side > 3) null else Sq(1) }; println(n.value == null)
    val sq: Sq? = null; val m: Lazy<Shape?> = lazy { sq }; println(m.value == null); val k = lazy { sq }; val kw: Lazy<Shape?> = k; println(kw.value == null)
    val i: Lazy<Number> = lazy { 1 }; println(i.value.toInt() + 1); val cmp: Lazy<Comparable<*>> = lazy { "x" }; println(cmp.value)
    val li = lazy { listOf(Sq(1)) }; val lw: Lazy<List<Shape>> = li; println(lw.value.size)
}
