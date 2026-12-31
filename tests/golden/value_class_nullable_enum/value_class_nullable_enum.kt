// P-865: a nullable value class with several properties as a property of an enum, of its entries and of an abstract member.
value class Pt(val x: Int, val y: String)
fun mk(): Pt? = Pt(1, "a")
fun none(): Pt? = null
fun one() = 1
var log = ""
fun note(p: Pt?): Pt? { log += "<$p>"; return p }

enum class E(val p: Pt?) { A(Pt(1, "a")), B(null), C(mk()), D(none()), F(note(Pt(2, "f"))); fun m() = p?.x ?: -1 }
enum class V(var p: Pt?, val n: Int) { A(mk(), 1), B(null, one()) }
enum class S(val p: Pt?, val q: Pt) { A(3), B(mk()), C(Pt(8, "c"), Pt(9, "d")); constructor(i: Int) : this(if (i > 2) Pt(i, "s") else null, Pt(i, "q")); constructor(o: Pt?) : this(note(o), Pt(0, "z")) }
enum class J(val i: Int) { A(1), B(2); val p: Pt? = pj(i); val r: Pt? = mk(); val u: Pt? = note(Pt(i, "u")); }
enum class O { A { override val p: Pt? = Pt(1, "oa"); override fun f(): Pt? = p; override fun g(q: Pt?) = q == null }, B { override val p: Pt? = null; override fun f(): Pt? = mk(); override fun g(q: Pt?) = q != null }, C { override val p: Pt? get() = mk(); override fun f(): Pt? = null; override fun g(q: Pt?) = true }; abstract val p: Pt?; abstract fun f(): Pt?; abstract fun g(q: Pt?): Boolean; open val o: Pt? = mk() }
enum class L(val l: List<Pt?>, val pr: Pair<Pt?, Int>) { A(listOf(mk(), null), mk() to 1) }
fun pj(i: Int): Pt? = if (i == 1) Pt(i, "j") else null
enum class H(val p: Pt?) { A(mk()), B(null) }
class W(val p: Pt?)
enum class G(p: Pt?) { A(mk()), B(null); val s = "$p"; val c = W(p) }
fun main() {
  println(E.A.p); println(E.B.p); println(E.A.p?.x); println(E.B.p == null); for (e in E.entries) println("$e ${e.p} ${e.m()} ${e.p == E.A.p}")
  println(V.A.p); V.A.p = null; println(V.A.p); V.B.p = Pt(4, "b"); println(V.B.p?.y); V.B.p = E.C.p; println("${V.B.p} ${V.B.n}")
  for (s in S.entries) println("$s ${s.p} ${s.q}")
  for (j in J.entries) { println("$j ${j.p} ${j.r} ${j.u}") }
  for (o in O.entries) println("$o ${o.p} ${o.f()} ${o.g(o.p)} ${o.o}")
  println(L.A.l); println(L.A.pr); for (h in H.entries) { println("${h.p} ${h.p}") }
  for (g in G.entries) println("${g.s} ${g.c.p}")
  println(log); val a: Any? = E.A.p; println(a is Pt); println(E.valueOf("A").p!!.x); println(E.entries.map { it.p }); println(E.entries.mapNotNull { it.p }.size); println(E.entries.firstOrNull { it.p == null }); println(E.entries.associateWith { it.p }.size)
}
