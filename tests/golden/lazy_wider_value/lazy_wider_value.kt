// P-859: a `Lazy` of a wider type in every place, made there or converted: the value is computed once, by the first read
interface Shape { fun area(): Int }
class Sq(val side: Int) : Shape { override fun area() = side * side; override fun toString() = "Sq($side)" }
class Ci(val r: Int) : Shape { override fun area() = 3 * r }
interface R { fun read(): Int }
var made = 0
fun mk(): Lazy<Sq> = lazy { made++; println("mk"); Sq(made) }
fun total(l: Lazy<Shape>) = l.value.area()
fun nul(l: Lazy<Any?>) = println(l.value)
fun mkS() = Sq(12)
fun <T> force(l: Lazy<T>): T = l.value
class H(val s: Lazy<Shape>, var a: Lazy<Any?> = lazy { 7 })
class P { val x: Shape by lazy { Sq(2) }; val y: Int? by lazy { 3 }; val z: List<Shape> by lazy { listOf(Sq(1)) }; val f: () -> Shape by lazy { { Sq(4) } }; val never: Int by lazy { throw IllegalStateException("no") } 
  val lv = lazy(LazyThreadSafetyMode.NONE) { object : R { override fun read() = 41 } }
  private val w by lazy { object { val k = 1; fun g() = k + 1 } }; fun wk() = w.k + w.g() }
abstract class A { abstract val r: Lazy<R>; abstract val q: R }
class B(val n: Int) : A() { override val r = lazy { object : R { override fun read() = n } }; override val q by lazy { object : R { override fun read() = n + 1 } } }
object Obj { val o = lazy { object : R { override fun read() = 51 } }; val ob by lazy { object : R { override fun read() = 52 } } }
class Co { companion object { val o = lazy { object : R { override fun read() = 61 } }; private val p = lazy { object : R { override fun read() = 62; val e = 63 } }; fun pe() = p.value.e } }
fun pick(n: Int): Lazy<Shape> = if (n > 0) lazy { Sq(n) } else lazy { Ci(n) }
fun early(n: Int): Lazy<Shape> { if (n > 0) return mk(); return lazy { Ci(1) } }
class G<T>(val v: T) { val l = lazy { object : R { override fun read() = v.toString().length } }; val m: Lazy<T> = lazy { v } }
fun main() {
    val l = mk(); val w: Lazy<Shape> = l; println("made $made"); println(w.value.area()); println(l.value.side); println(w.value === l.value); println(made)
    println(total(mk())); println(total(l)); println(total(lazy { Ci(2) })); nul(l); nul(lazy { null }); nul(lazy { 5 })
    val i = lazy { 5 }; val iq: Lazy<Int?> = i; println(iq.value); val ia: Lazy<Any> = i; println(ia.value is Int)
    val mkf = { Sq(11) }; val fl: Lazy<Shape> = lazy(mkf); println(fl.value.area()); val fr: Lazy<Shape> = lazy(::mkS); println(fr.value.area())
    val h = H(l); println(h.s.value.area()); println(h.a.value); h.a = l; println(h.a.value); h.a = lazy { "s" }; println(h.a.value)
    val p = P(); println(p.x.area()); println(p.y); println(p.z.size); println(p.f().area()); println(p.lv.value.read()); println(p.wk()); try { println(p.never) } catch (e: IllegalStateException) { println(e.message) }
    val b = B(8); println(b.r.value.read()); println(b.q.read()); val a: A = b; println(a.r.value.read()); println(a.q.read())
    println(Obj.o.value.read()); println(Obj.ob.read()); println(Co.o.value.read()); println(Co.pe())
    println(pick(2).value.area()); println(pick(0).value.area()); println(early(1).value.area()); println(early(0).value.area())
    println(G("abc").l.value.read()); println(G(5).m.value)
    val ls: List<Lazy<Shape>> = listOf(lazy { Sq(5) }, l, lazy { Ci(3) }); println(ls.map { it.value.area() })
    val two = listOf(lazy { Sq(5) }, lazy { Ci(3) }); println(two.map { it.value.area() })
    val x = if (made > 0) lazy { object : R { override fun read() = 71 } } else lazy { object : R { override fun read() = 72 } }; println(x.value.read())
    var v: Lazy<Shape> = lazy { Sq(6) }; println(v.value.area()); v = lazy { Ci(6) }; println(v.value.area()); v = l; println(v.value.area())
    println(force(l).side); val fs: Shape = force(l); println(fs.area())
    val m = mapOf(1 to lazy { object : R { override fun read() = 81 } }); println(m.getValue(1).value.read())
    val pr: Pair<Lazy<Shape>, Int> = lazy { Sq(3) } to 1; println(pr.first.value.area())
    val lam: () -> Lazy<Shape> = { lazy { Sq(7) } }; println(lam().value.area())
    val e: Lazy<Shape> = try { l } catch (e: Exception) { lazy { Ci(1) } }; println(e.value.area())
    val nested = lazy { lazy { object : R { override fun read() = 91 } } }; println(nested.value.value.read())
    val apply = lazy { object : R { override fun read() = 92 } }.also { println("also ${it.value.read()}") }; println(apply.value.read())
}
