// P-865: the property of an enum overrides one of an interface or an abstract one, also a `T?` and a `var`.
value class Pt(val x: Int, val y: String)
interface HV { var p: Pt?; fun get(): Pt? = p }
enum class H(override var p: Pt?) : HV { A(Pt(1, "a")), B(null); fun own() = p?.x; fun set(q: Pt?) { p = q } }
enum class Q { A { override var p: Pt? = Pt(1, "oa"); override fun m() = p?.y ?: "none"; override fun n() { p = null } }, B { override var p: Pt? = null; override fun m() = if (p == null) "nil" else p!!.y; override fun n() { p = Pt(3, "b") } }; abstract var p: Pt?; abstract fun m(): String; abstract fun n() }
class K(override var p: Pt?) : HV
fun show(h: HV) { println(h.p); h.p = h.p?.let { Pt(it.x + 1, it.y) }; println("${h.p} ${h.get()} ${h.p == null}"); h.p = Pt(8, "s"); println(h.p!!.x) }
fun variables() { show(H.A); show(H.B); show(K(null)); println("${H.A.own()} ${H.A.p?.y}"); H.A.set(null); println("${H.A.own()} ${H.A.p}"); H.A.p = Pt(4, "z"); println(H.A.p)
  for (q in Q.entries) { println("${q.p} ${q.m()}"); q.n(); println("${q.p} ${q.m()} ${q.p == null}"); q.p = Pt(6, "k"); println(q.m()); val v = q.p; println(v?.x) }
  println(H.entries.map(H::p)); val r = Q.A::p; println(r()); println(H.entries.map { it.p }.toString() + H.B.p) }
interface S<T> { val v: T? }
enum class Z { A { override val p: Pt? = null; override fun f(): Pt? = p; override fun g() = p == null }, B { override val p: Pt? = Pt(1, "q"); override fun f(): Pt? = p; override fun g() = p?.x == 1 }; abstract val p: Pt?; abstract fun f(): Pt?; abstract fun g(): Boolean }
enum class T1(override val v: Int?) : S<Int> { A(1), B(null) { val z = 5; fun k() = v } ; fun own() = v }
enum class T2 : S<Int> { A { override val v: Int? = null; override fun k() = v }, B { override val v: Int? = 7; override fun k() = v }; abstract fun k(): Int? }
enum class T3(override val v: Pt?) : S<Pt> { A(Pt(1, "s")), B(null); fun own() = v?.y }
enum class T4 : S<Pt> { A { override val v: Pt? = null; override fun k() = v }, B { override val v: Pt? = Pt(2, "t"); override fun k() = v }; abstract fun k(): Pt? }
fun <T> rd(s: S<T>) = s.v
fun main() { for (z in Z.entries) println("${z.p} ${z.f()} ${z.g()}"); for (t in T1.entries) println("${t.v} ${t.own()} ${rd(t)}"); for (t in T2.entries) println("${t.v} ${t.k()} ${rd(t)}")
 for (t in T3.entries) println("${t.v} ${t.own()} ${rd(t)}"); for (t in T4.entries) println("${t.v} ${t.k()} ${rd(t)}")
 variables() }
