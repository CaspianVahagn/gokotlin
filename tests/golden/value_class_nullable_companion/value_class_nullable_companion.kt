// P-865: a nullable value class with several properties in a companion object that is initialised lazily.
value class Pt(val x: Int, val y: String)
fun mk(): Pt? = Pt(1, "a")
fun none(): Pt? = null
fun one() = 1
var log = ""
fun note(p: Pt?): Pt? { log += "<$p>"; return p }

class C { companion object { val z: Pt? = mk(); val n: Pt? = none(); val l: Pt? = null; var v: Pt? = mk(); val k = one(); val nn: Pt = Pt(k, "n"); val i: Pt?
  init { i = if (k == 1) Pt(5, "i") else null }
  val w: Pt? = if (k == 1) v else null; val p: Pair<Pt?, Int> = mk() to 1; val ls: List<Pt?> = listOf(mk(), null)
  lateinit var late: Pr
  private var hid: Pt? = null
  fun set(p: Pt?) { hid = p; v = p }
  fun get() = hid
} }
class Pr(val p: Pt?)
object O { val z: Pt? = mk(); var v: Pt? = null; val k = one() }
interface I { companion object { val z: Pt? = mk(); val k = one() } }
class D(val a: Pt?) { companion object { val z: D = D(mk()); val zn: D? = D(null); val k = one() } }
fun show(p: Pt?) = if (p == null) "null!" else "${p.x}${p.y}"
fun main() {
  println("${C.z} ${C.n} ${C.l} ${C.v} ${C.k} ${C.nn} ${C.i} ${C.w} ${C.p} ${C.ls}")
  val q = C.z; println("${q?.x} ${q == null} ${C.z == null} ${C.n == null} ${C.z?.y} ${C.n?.y} ${C.z == Pt(1, "a")} ${C.z == C.n} ${C.z == C.v} ${C.z!!.x}")
  C.v = null; println(C.v); C.v = Pt(9, "v"); println(C.v); C.v = C.n; println(C.v == null); C.set(C.z); println(C.get()); println(C.v); C.set(null); println(C.get())
  println(show(C.z) + show(C.n) + show(C.nn) + show(C.i)); C.late = Pr(C.z); println(C.late.p)
  val a: Any? = C.z; println(a); println(a is Pt); val b: Any? = C.n; println(b == null)
  println("${O.z} ${O.v} ${O.k}"); O.v = O.z; println(O.v?.x); println("${I.z} ${I.k}"); println("${D.z.a} ${D.zn?.a} ${D.zn?.a == null}")
  println(C.n ?: Pt(7, "e")); println((C.z ?: C.nn).x); println(when (val s = C.z) { null -> "n"; else -> s.y }); println(listOf(C.z, C.n)); println(C.z?.let { it.x + 1 })
  val f = { C.z }; println(f()); if (C.v == null) println("vn"); val zz = C.z; if (zz != null) println(zz.x)
}
