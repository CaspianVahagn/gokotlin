// P-663: `===` and `==` of objects and classes of different types that meet in an inlined body: false, and both operands run
object S { var n = 0; override fun toString() = "S" }
object T
object Loud { init { println("Loud starts") }; val k = 1 }
class A(val v: Int)
data class D(val v: Int)
class E(val v: Int) { override fun equals(other: Any?): Boolean { println("equals of E"); return other is D && other.v == v }; override fun hashCode() = v }
open class B(val v: Int)
class C(v: Int) : B(v)
interface I
class J : I
inline fun f(o: Any) = o === S
inline fun g(o: Any?) = o == S
inline fun h(o: Any) = o !== S && o != T
inline fun <X> same(a: X, b: X) = a === b
inline fun <X> eq(a: X, b: X) = a == b
var t = ""
fun <X> tr(s: String, x: X): X { t += s; return x }
fun main() {
    println("${f(T)} ${f(S)} ${f(A(1))} ${f("a")} ${g(T)} ${g(S)} ${g(null)} ${g(D(1))} ${h(T)} ${h(S)} ${h(A(2))}")
    println(f(Loud))
    if (f(tr("a", A(1)))) println("same") else println("other $t")
    val a = A(1); val d = D(1); val c = C(1); val b: B = c; val i: I = J()
    println("${same<Any>(a, d)} ${same<Any>(a, a)} ${same<Any>(b, c)} ${same<Any>(b, a)} ${same<Any>(i, a)} ${same<B>(B(1), c)}")
    println("${eq<Any>(a, d)} ${eq<Any>(d, a)} ${eq<Any>(d, D(1))} ${eq<Any>(b, c)} ${eq<Any>(T, a)}")
    val an: A? = if (t == "") a else null; val dn: D? = if (t == "") d else null
    println("${same<Any?>(an, dn)} ${same<Any?>(an, d)} ${eq<Any?>(a, dn)}")
    println(eq<Any>(tr("x", a), tr("y", d)).toString() + t)
}
